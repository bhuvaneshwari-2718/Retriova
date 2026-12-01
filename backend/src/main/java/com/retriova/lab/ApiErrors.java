package com.retriova.lab;

import java.util.stream.Collectors;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.http.*;
import org.springframework.web.context.request.WebRequest;

@RestControllerAdvice
class ApiErrors extends ResponseEntityExceptionHandler {
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException error,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var message = error.getFieldErrors().stream()
                .map(field -> field.getField() + " " + field.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return handleExceptionInternal(error, ProblemDetail.forStatusAndDetail(status, message), headers, status, request);
    }

    @ExceptionHandler(DataAccessException.class)
    ProblemDetail storageUnavailable(DataAccessException error) {
        logger.error("Storage operation failed", error);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Storage temporarily unavailable");
    }
}
