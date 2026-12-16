package com.example.hr.leave;

import com.example.hr.leave.LeaveDtos.CarryOverRequest;
import com.example.hr.leave.LeaveDtos.CarryOverResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Leave")
@SecurityRequirement(name = "bearerAuth")
class LeaveCarryOverController {

    private final LeaveBalanceService balances;

    LeaveCarryOverController(LeaveBalanceService balances) {
        this.balances = balances;
    }

    @PostMapping({"/api/leaves/carry-over", "/api/leave/carry-over"})
    @Operation(summary = "Carry over unused ANNUAL leave days from one year to the next (HR/ADMIN)")
    CarryOverResponse carryOver(@Valid @RequestBody CarryOverRequest body) {
        return balances.carryOverBalances(body.fromYear(), body.toYear(), body.maxCarryOverDays());
    }
}
