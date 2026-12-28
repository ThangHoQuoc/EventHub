package com.eventhub.eventhub_backend.common.exception;

import com.eventhub.eventhub_backend.common.response.ApiResponse;
import org.hibernate.query.sqm.PathElementException;
import org.hibernate.query.sqm.UnknownPathException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Map<String, String>>> handleValidationException(
            MethodArgumentNotValidException exception
    ) {

        Map<String, String> errors = new HashMap<>();

        exception.getBindingResult()
                .getFieldErrors()
                .forEach(error ->
                        errors.put(
                                error.getField(),
                                error.getDefaultMessage()
                        )
                );

        return ResponseEntity
                .badRequest()
                .body(
                        ApiResponse.<Map<String, String>>builder()
                                    .code(ErrorCode.VALIDATION_ERROR.getCode())
                                .message(ErrorCode.VALIDATION_ERROR.getMessage())
                                .result(errors)
                                .build()
                );
    }

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiResponse<Void>> handleAppException(
            AppException exception
    ) {
        ErrorCode errorCode = exception.getErrorCode();

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .code(errorCode.getCode())
                .message(errorCode.getMessage())
                .build();

        return ResponseEntity
                .status(errorCode.getHttpStatus())
                .body(response);
    }

    /** Body không đọc được (JSON hỏng, sai kiểu) hoặc sort theo thuộc tính không tồn tại: lỗi của request, không phải lỗi đăng nhập. */
    @ExceptionHandler({HttpMessageNotReadableException.class, PropertyReferenceException.class})
    public ResponseEntity<ApiResponse<Void>> handleInvalidInput(Exception exception) {
        return handleAppException(new AppException(ErrorCode.INVALID_REQUEST));
    }

    /**
     * Sort sai trên truy vấn JPQL/Criteria được Spring bọc trong InvalidDataAccessApiUsageException.
     * Chỉ đổi thành 400 khi nguyên nhân là thuộc tính không tồn tại; các trường hợp khác là lỗi của server.
     */
    @ExceptionHandler(InvalidDataAccessApiUsageException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidDataAccess(InvalidDataAccessApiUsageException exception) {
        Throwable root = NestedExceptionUtils.getMostSpecificCause(exception);
        if (root instanceof UnknownPathException || root instanceof PathElementException) {
            return handleAppException(new AppException(ErrorCode.INVALID_REQUEST));
        }
        throw exception;
    }

    /** Hai người cùng sửa một bản ghi có @Version: người lưu sau phải tải lại. */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ApiResponse<Void>> handleConcurrentUpdate(OptimisticLockingFailureException exception) {
        return handleAppException(new AppException(ErrorCode.CONCURRENT_UPDATE));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResourceFound(
            NoResourceFoundException exception
    ) {
        ErrorCode errorCode = ErrorCode.RESOURCE_NOT_FOUND;

        return ResponseEntity
                .status(errorCode.getHttpStatus())
                .body(
                        ApiResponse.<Void>builder()
                                .code(errorCode.getCode())
                                .message(errorCode.getMessage())
                                .result(null)
                                .build()
                );
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException exception
    ) {
        ErrorCode errorCode = ErrorCode.METHOD_NOT_ALLOWED;

        return ResponseEntity
                .status(errorCode.getHttpStatus())
                .body(
                        ApiResponse.<Void>builder()
                                .code(errorCode.getCode())
                                .message(errorCode.getMessage())
                                .result(null)
                                .build()
                );
    }
}