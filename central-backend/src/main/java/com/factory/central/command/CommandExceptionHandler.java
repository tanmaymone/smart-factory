package com.factory.central.command;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = CommandController.class)
public class CommandExceptionHandler {

    @ExceptionHandler(CommandException.class)
    public ResponseEntity<CommandErrorResponse> handleCommand(CommandException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(CommandErrorResponse.of(ex.getCode(), ex.getMessage(), ex.getCommandId(), ex.getFieldErrors()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<CommandErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        List<CommandErrorResponse.FieldErrorDetail> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toDetail)
                .toList();
        return ResponseEntity.badRequest()
                .body(CommandErrorResponse.of(
                        CommandErrorCode.VALIDATION_FAILED, "Request validation failed", null, fieldErrors));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<CommandErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(CommandErrorResponse.of(
                        CommandErrorCode.VALIDATION_FAILED, "Malformed or unreadable request body"));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<CommandErrorResponse> handleDataAccess(DataAccessException ex) {
        Optional<String> sqlState = sqlState(ex);
        if (sqlState.filter("57014"::equals).isPresent()
                || ex instanceof org.springframework.dao.QueryTimeoutException) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(CommandErrorResponse.of(
                            CommandErrorCode.QUERY_TIMEOUT, "Query timed out", null, List.of()));
        }
        if (sqlState.filter("P0001"::equals).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(CommandErrorResponse.of(
                            CommandErrorCode.COMMAND_AUDIT_IMMUTABLE,
                            "Command audit record is immutable",
                            null,
                            List.of()));
        }
        if (sqlState.filter("23505"::equals).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(CommandErrorResponse.of(
                            CommandErrorCode.VALIDATION_FAILED,
                            "Command audit row already exists",
                            null,
                            List.of()));
        }
        if (sqlState.filter("23514"::equals).isPresent()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(CommandErrorResponse.of(
                            CommandErrorCode.VALIDATION_FAILED,
                            "Invalid command audit field value",
                            null,
                            List.of()));
        }
        throw ex;
    }

    private static Optional<String> sqlState(Throwable ex) {
        Throwable current = ex;
        for (int depth = 0; depth < 16 && current != null; depth++) {
            if (current instanceof SQLException sql) {
                return Optional.ofNullable(sql.getSQLState());
            }
            current = current.getCause();
        }
        return Optional.empty();
    }

    private CommandErrorResponse.FieldErrorDetail toDetail(FieldError error) {
        return new CommandErrorResponse.FieldErrorDetail(error.getField(), error.getDefaultMessage());
    }
}
