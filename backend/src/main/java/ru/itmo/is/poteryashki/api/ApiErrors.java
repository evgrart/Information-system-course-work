package ru.itmo.is.poteryashki.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.sql.SQLException;
import java.util.NoSuchElementException;

@RestControllerAdvice(basePackageClasses = ApiConfiguration.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class ApiErrors {
    @ExceptionHandler({NoSuchElementException.class, FileNotFoundException.class, EmptyResultDataAccessException.class})
    ProblemDetail missing() {
        return problem(HttpStatus.NOT_FOUND, "Запись не найдена.");
    }

    @ExceptionHandler(SecurityException.class)
    ProblemDetail forbidden() {
        return problem(HttpStatus.FORBIDDEN, "Действие недоступно для текущего участника.");
    }

    @ExceptionHandler(org.springframework.security.authentication.BadCredentialsException.class)
    ProblemDetail credentials() {
        return problem(HttpStatus.UNAUTHORIZED, "Неверные учётные данные или недействительная сессия.");
    }

    @ExceptionHandler({
            IllegalArgumentException.class, ConstraintViolationException.class,
            org.springframework.validation.BindException.class, ServletRequestBindingException.class,
            HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MaxUploadSizeExceededException.class,
    })
    ProblemDetail invalid() {
        return problem(HttpStatus.BAD_REQUEST, "Проверьте поля и формат запроса.");
    }

    @ExceptionHandler({DataAccessException.class, org.springframework.transaction.TransactionSystemException.class})
    ProblemDetail database(RuntimeException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (!(cause instanceof SQLException sql) || sql.getSQLState() == null) continue;
            return switch (sql.getSQLState()) {
                case "42501" -> forbidden();
                case "23505" -> problem(HttpStatus.CONFLICT, "Запись с такими данными уже существует.");
                case "P0001" -> problem(HttpStatus.CONFLICT, "Операция недоступна в текущем состоянии.");
                case "P0002" -> missing();
                case "23502", "23503", "23514", "22001", "22003", "22007", "22023" -> invalid();
                default -> problem(HttpStatus.INTERNAL_SERVER_ERROR, "Ошибка при выполнении операции.");
            };
        }
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Ошибка при выполнении операции.");
    }

    @ExceptionHandler(IOException.class)
    ProblemDetail storage() {
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Хранилище файлов недоступно.");
    }

    static void write(ObjectMapper json, HttpServletResponse response, HttpStatus status, String detail)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), problem(status, detail));
    }

    private static ProblemDetail problem(HttpStatus status, String detail) {
        return ProblemDetail.forStatusAndDetail(status, detail);
    }
}
