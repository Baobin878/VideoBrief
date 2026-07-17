package com.baobin.videobrief.auth;

public class InvalidCredentialsException extends RuntimeException {
    public InvalidCredentialsException() {
        super("Incorrect username or password. If this is your first visit, create an account first.");
    }
}
