package com.blastradius.scan;

final class ScanError extends RuntimeException {
    final int status;

    ScanError(int status, String code) {
        super(code);
        this.status = status;
    }
}
