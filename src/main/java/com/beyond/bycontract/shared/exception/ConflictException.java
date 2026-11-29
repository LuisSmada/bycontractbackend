package com.beyond.bycontract.shared.exception;

// Conflit avec l'état actuel des données (doublon...). Mappée en HTTP 409.
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
