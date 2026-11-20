package com.leonycosta.ward.check;

// The address points to the internal network (or is not http/https): Ward does not call it.
public class BlockedAddressException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public BlockedAddressException() {
        super("blocked address");
    }
}
