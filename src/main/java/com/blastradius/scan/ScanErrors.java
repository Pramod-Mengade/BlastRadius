package com.blastradius.scan;

import org.springframework.dao.DataAccessException;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ScanErrors extends ResponseEntityExceptionHandler {
    @ExceptionHandler(ScanError.class)
    ProblemDetail scan(ScanError error) {
        return problem(error.status, error.getMessage());
    }

    @ExceptionHandler(DataAccessException.class)
    ProblemDetail database() {
        return problem(503, "STORAGE_UNAVAILABLE");
    }

    private ProblemDetail problem(int status, String code) {
        var detail = ProblemDetail.forStatus(status);
        detail.setProperty("code", code);
        return detail;
    }
}
