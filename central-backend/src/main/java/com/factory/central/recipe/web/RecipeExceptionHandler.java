package com.factory.central.recipe.web;

import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeErrorResponse;
import com.factory.central.recipe.domain.RecipeException;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(
        basePackageClasses = {
            ProcessContextController.class,
            RecipeController.class,
            BatchRunController.class,
            RecipeRuleController.class,
            AutomationPolicyController.class,
            BatchAutomationController.class,
            RecipeBacktestController.class,
            RecipeDemoController.class
        })
public class RecipeExceptionHandler {

    @ExceptionHandler(RecipeException.class)
    public ResponseEntity<RecipeErrorResponse> handleRecipe(RecipeException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(RecipeErrorResponse.of(ex.getCode(), ex.getMessage(), ex.getFieldErrors()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<RecipeErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        List<RecipeErrorResponse.FieldErrorDetail> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> new RecipeErrorResponse.FieldErrorDetail(err.getField(), err.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest()
                .body(RecipeErrorResponse.of(RecipeErrorCode.VALIDATION_FAILED, "Request validation failed", fields));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<RecipeErrorResponse> handleMissingParam(MissingServletRequestParameterException ex) {
        String name = ex.getParameterName() == null ? "parameter" : ex.getParameterName();
        return ResponseEntity.badRequest()
                .body(RecipeErrorResponse.of(
                        RecipeErrorCode.VALIDATION_FAILED,
                        "Request validation failed",
                        List.of(new RecipeErrorResponse.FieldErrorDetail(name, "must not be blank"))));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<RecipeErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String name = ex.getName() == null ? "parameter" : ex.getName();
        return ResponseEntity.badRequest()
                .body(RecipeErrorResponse.of(
                        RecipeErrorCode.INVALID_PARAMETER,
                        "Invalid value for parameter '" + name + "'",
                        List.of(new RecipeErrorResponse.FieldErrorDetail(name, "must be a valid value"))));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<RecipeErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest()
                .body(RecipeErrorResponse.of(RecipeErrorCode.VALIDATION_FAILED, "Malformed or unreadable request body"));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<RecipeErrorResponse> handleIntegrity(DataIntegrityViolationException ex) {
        String message = constraintMessage(ex);
        if (message == null) {
            throw ex;
        }
        if (message.contains("uq_recipe_site_line_code")) {
            return conflict(RecipeErrorCode.RECIPE_CODE_EXISTS, "Recipe code already exists for site/line");
        }
        if (message.contains("uq_recipe_version_recipe_num")) {
            return conflict(RecipeErrorCode.RECIPE_VERSION_NUMBER_EXISTS, "Recipe version number already exists");
        }
        if (message.contains("uq_recipe_phase_version_order")) {
            return conflict(RecipeErrorCode.DUPLICATE_PHASE_ORDER, "Duplicate phase sequence order");
        }
        if (message.contains("uq_recipe_phase_version_code")) {
            return conflict(RecipeErrorCode.DUPLICATE_PHASE_CODE, "Duplicate phase code");
        }
        if (message.toLowerCase().contains("uq_batch_run_active_per_line")) {
            return conflict(RecipeErrorCode.ACTIVE_BATCH_ALREADY_EXISTS, "Active batch already exists on line");
        }
        if (message.contains("uq_batch_run_site_line_code")) {
            return conflict(RecipeErrorCode.BATCH_CODE_EXISTS, "Batch code already exists on line");
        }
        if (message.contains("uq_recipe_rule_version_key")) {
            return conflict(RecipeErrorCode.RULE_KEY_EXISTS, "Rule key already exists for version");
        }
        throw ex;
    }

    private static String constraintMessage(DataIntegrityViolationException ex) {
        Throwable root = NestedExceptionUtils.getMostSpecificCause(ex);
        if (root instanceof ConstraintViolationException hibernate && hibernate.getConstraintName() != null) {
            return hibernate.getConstraintName().toLowerCase();
        }
        return root.getMessage() == null ? null : root.getMessage().toLowerCase();
    }

    private static ResponseEntity<RecipeErrorResponse> conflict(String code, String message) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(RecipeErrorResponse.of(code, message));
    }
}