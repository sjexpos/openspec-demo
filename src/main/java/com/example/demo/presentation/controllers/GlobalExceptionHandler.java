/**********
 This project is free software; you can redistribute it and/or modify it under
 the terms of the GNU General Public License as published by the
 Free Software Foundation; either version 3.0 of the License, or (at your
 option) any later version. (See <https://www.gnu.org/licenses/gpl-3.0.html>.)

 This project is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the GNU General Public License for
 more details.

 You should have received a copy of the GNU General Public License
 along with this project; if not, write to the Free Software Foundation, Inc.,
 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301  USA
 **********/
// Copyright (c) 2026-2027 Sergio Exposito.  All rights reserved.              

package com.example.demo.presentation.controllers;

import com.example.demo.application.exceptions.ConflictException;
import com.example.demo.application.exceptions.NotFoundException;
import com.example.demo.domain.repositories.BlobStorageException;
import com.example.demo.presentation.api.ErrorResponse;
import com.example.demo.presentation.api.FieldError;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

  @ExceptionHandler(NotFoundException.class)
  public ResponseEntity<ErrorResponse> handleNotFound(
      NotFoundException ex, HttpServletRequest request) {
    List<FieldError> fieldErrors = List.of(new FieldError("general", ex.getMessage()));
    return build(HttpStatus.NOT_FOUND, request, fieldErrors);
  }

  @ExceptionHandler(ConflictException.class)
  public ResponseEntity<ErrorResponse> handleConflict(
      ConflictException ex, HttpServletRequest request) {
    List<FieldError> fieldErrors = List.of(new FieldError("general", ex.getMessage()));
    return build(HttpStatus.CONFLICT, request, fieldErrors);
  }

  /**
   * Maps an unexpected persistence-layer data-integrity violation to a sanitized {@code 409
   * Conflict}.
   *
   * <p>The response carries the fixed message {@code "The operation conflicts with existing
   * data"} on the {@code data_integrity} field. The raw exception — which may embed SQL text,
   * constraint names or stack-trace material — is logged server-side at ERROR level and never
   * returned to the client.
   *
   * @param ex the data-integrity violation raised by the persistence layer
   * @param request the current HTTP request, used to report the path
   * @return a {@code 409} error response with the sanitized fixed message
   */
  @ExceptionHandler(DataIntegrityViolationException.class)
  public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(
      DataIntegrityViolationException ex, HttpServletRequest request) {
    log.error("Data integrity violation while serving {}", request.getRequestURI(), ex);
    List<FieldError> fieldErrors =
        List.of(new FieldError("data_integrity", "The operation conflicts with existing data"));
    return build(HttpStatus.CONFLICT, request, fieldErrors);
  }

  @ExceptionHandler(WebExchangeBindException.class)
  public ResponseEntity<ErrorResponse> handleBeanValidation(
      WebExchangeBindException ex, HttpServletRequest request) {
    List<FieldError> errors =
        ex.getFieldErrors().stream()
            .map(error -> new FieldError(error.getField(), error.getDefaultMessage()))
            .toList();
    return build(HttpStatus.BAD_REQUEST, request, errors);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ErrorResponse> handleValidation(
      MethodArgumentNotValidException ex, HttpServletRequest request) {
    List<FieldError> fieldErrors =
        ex.getBindingResult().getFieldErrors().stream()
            .map(fe -> new FieldError(fe.getField(), fe.getDefaultMessage()))
            .toList();
    return build(HttpStatus.BAD_REQUEST, request, fieldErrors);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ErrorResponse> handleMessageNotReadable(
      HttpMessageNotReadableException ex, HttpServletRequest request) {
    List<FieldError> fieldErrors =
        List.of(new FieldError("general", "Malformed or missing request body"));
    return build(HttpStatus.BAD_REQUEST, request, fieldErrors);
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<ErrorResponse> handleArgumentTypeMismatch(
      MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
    List<FieldError> fieldErrors =
        List.of(new FieldError(ex.getName(), "Invalid value for parameter: " + ex.getName()));
    return build(HttpStatus.BAD_REQUEST, request, fieldErrors);
  }

  @ExceptionHandler(NoResourceFoundException.class)
  public ResponseEntity<ErrorResponse> handleNotFound(
      NoResourceFoundException ex, HttpServletRequest request) {
    List<FieldError> fieldErrors = List.of(new FieldError("general", "Resource not found"));
    return build(HttpStatus.NOT_FOUND, request, fieldErrors);
  }

  @ExceptionHandler(BlobStorageException.class)
  public ResponseEntity<ErrorResponse> handleBlobStorage(
      BlobStorageException ex, HttpServletRequest request) {
    log.error("Blob storage operation failed", ex);
    List<FieldError> fieldErrors =
        List.of(new FieldError("general", "Blob storage is currently unavailable"));
    return build(HttpStatus.BAD_GATEWAY, request, fieldErrors);
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  public ResponseEntity<ErrorResponse> handleMethodNotSupported(
      HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
    List<FieldError> fieldErrors = List.of(new FieldError("general", "Method not allowed"));
    return build(HttpStatus.METHOD_NOT_ALLOWED, request, fieldErrors);
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ErrorResponse> handleGeneric(Exception ex, HttpServletRequest request) {
    log.error("An unexpected error occurred", ex);
    List<FieldError> fieldErrors =
        List.of(new FieldError("general", "An unexpected error occurred"));
    return build(HttpStatus.INTERNAL_SERVER_ERROR, request, fieldErrors);
  }

  private ResponseEntity<ErrorResponse> build(
      HttpStatus status, HttpServletRequest request, List<FieldError> errors) {
    return ResponseEntity.status(status).body(buildError(status, request.getRequestURI(), errors));
  }

  private ErrorResponse buildError(HttpStatus status, String path, List<FieldError> errors) {
    return new ErrorResponse(Instant.now().toString(), status.value(), path, errors);
  }
}
