package com.example.hr.payroll;

import com.example.hr.employee.Role;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PayrollAdjustmentsIntegrationTest extends AbstractPayrollIntegrationTest {

    @Test
    void adjustmentsFlowIntoPayslipPdfExcelAndLockAfterFinalization() throws Exception {
        String admin = adminToken();
        NewEmployee hr = createEmployee(admin, "Adj HR", Role.HR, null);
        String hrToken = login(hr.email(), hr.password());
        NewEmployee staff = createEmployee(hrToken, "Bonus Staff", Role.EMPLOYEE, null, null,
                REFERENCE_SALARY);
        String staffToken = login(staff.email(), staff.password());

        buildReferenceMarch(hrToken, staff.id());

        // Non-HR cannot list or create adjustments.
        getAs(staffToken, "/api/payroll/adjustments?year=" + MONTH_YEAR + "&month=" + MONTH)
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/payroll/adjustments")
                        .header("Authorization", bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "employeeId", staff.id(),
                                "year", MONTH_YEAR,
                                "month", MONTH,
                                "type", "BONUS",
                                "amount", 500,
                                "reason", "Not allowed"))))
                .andExpect(status().isForbidden());

        // HR adds a bonus, an allowance, and a deduction, then deletes a stray adjustment.
        JsonNode bonus = body(mvc.perform(post("/api/payroll/adjustments")
                        .header("Authorization", bearer(hrToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "employeeId", staff.id(),
                                "year", MONTH_YEAR,
                                "month", MONTH,
                                "type", "BONUS",
                                "amount", new BigDecimal("1000.00"),
                                "reason", "Spot excellence award"))))
                .andExpect(status().isCreated()));

        mvc.perform(post("/api/payroll/adjustments")
                        .header("Authorization", bearer(hrToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "employeeId", staff.id(),
                                "year", MONTH_YEAR,
                                "month", MONTH,
                                "type", "DEDUCTION",
                                "amount", new BigDecimal("250.00"),
                                "reason", "Badge replacement"))))
                .andExpect(status().isCreated());

        JsonNode tempAdj = body(mvc.perform(post("/api/payroll/adjustments")
                        .header("Authorization", bearer(hrToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "employeeId", staff.id(),
                                "year", MONTH_YEAR,
                                "month", MONTH,
                                "type", "ALLOWANCE",
                                "amount", new BigDecimal("100.00"),
                                "reason", "Duplicate entry"))))
                .andExpect(status().isCreated()));
        mvc.perform(delete("/api/payroll/adjustments/" + tempAdj.path("id").asText())
                        .header("Authorization", bearer(hrToken)))
                .andExpect(status().isNoContent());

        JsonNode listed = body(getAs(hrToken,
                "/api/payroll/adjustments?year=" + MONTH_YEAR + "&month=" + MONTH + "&employeeId=" + staff.id())
                .andExpect(status().isOk()));
        assertThat(listed).hasSize(2);

        // Create run: reference gross without adjustments is 8625.00; with +1000 - 250 -> 9375.00.
        JsonNode run = createRunOk(hrToken, MONTH_YEAR, MONTH);
        UUID runId = runIdOf(run);
        JsonNode slip = payslipOf(run, staff.id());
        assertThat(slip.path("adjustmentAdditions").decimalValue()).isEqualByComparingTo("1000.00");
        assertThat(slip.path("adjustmentDeductions").decimalValue()).isEqualByComparingTo("250.00");
        assertThat(slip.path("grossEarnings").decimalValue()).isEqualByComparingTo("9375.00");
        assertThat(slip.path("adjustments")).hasSize(2);

        // PDF renders the adjustment descriptions and amounts.
        UUID payslipId = UUID.fromString(slip.path("id").asText());
        byte[] pdfBytes = payslipPdf(hrToken, payslipId).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("Spot excellence award").contains("1000.00");
            assertThat(text).contains("Badge replacement").contains("-250.00");
        }

        // Excel preserves columns 0..21 and appends adjustment totals at columns 22 & 23.
        byte[] xlsxBytes = getAs(hrToken, "/api/payroll/runs/" + runId + "/export.xlsx")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
            Sheet sheet = wb.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(21).getStringCellValue()).isEqualTo("Net pay");
            assertThat(sheet.getRow(0).getCell(22).getStringCellValue()).isEqualTo("Adjustments (additions)");
            assertThat(sheet.getRow(0).getCell(23).getStringCellValue()).isEqualTo("Adjustments (deductions)");
            Row staffRow = null;
            for (int i = 1; i < sheet.getLastRowNum(); i++) {
                if ("Bonus Staff".equals(sheet.getRow(i).getCell(1).getStringCellValue())) {
                    staffRow = sheet.getRow(i);
                }
            }
            assertThat(staffRow).isNotNull();
            assertThat(staffRow.getCell(22).getNumericCellValue()).isEqualTo(1000.00);
            assertThat(staffRow.getCell(23).getNumericCellValue()).isEqualTo(250.00);
        }

        // Once finalized, creating or deleting adjustments for that month is refused with 409.
        finalizeRun(hrToken, runId).andExpect(status().isOk());

        mvc.perform(post("/api/payroll/adjustments")
                        .header("Authorization", bearer(hrToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "employeeId", staff.id(),
                                "year", MONTH_YEAR,
                                "month", MONTH,
                                "type", "BONUS",
                                "amount", 100,
                                "reason", "Too late"))))
                .andExpect(status().isConflict());

        mvc.perform(delete("/api/payroll/adjustments/" + bonus.path("id").asText())
                        .header("Authorization", bearer(hrToken)))
                .andExpect(status().isConflict());
    }
}
