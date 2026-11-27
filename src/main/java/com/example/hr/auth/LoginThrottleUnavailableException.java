package com.example.hr.auth;

public class LoginThrottleUnavailableException extends RuntimeException {

    public LoginThrottleUnavailableException() {
        super("Sign-in is temporarily unavailable. Please try again shortly.");
    }
}
