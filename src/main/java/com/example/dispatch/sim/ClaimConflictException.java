package com.example.dispatch.sim;

/** Thrown inside the claim transaction when a unit was taken by someone else; triggers a rollback. */
public class ClaimConflictException extends RuntimeException {
    public ClaimConflictException(String message) { super(message); }
}
