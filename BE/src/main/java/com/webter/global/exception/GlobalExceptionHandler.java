package com.webter.global.exception;

import com.webter.global.response.ApiResponse;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 모든 예외를 ApiResponse 형식의 오류 응답으로 바꾼다.
 * 본문 파싱 실패·405 같은 표준 MVC 예외는 ResponseEntityExceptionHandler가 상태를 정하고, 여기서 본문만 공통 형식으로 감싼다.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	@ExceptionHandler(com.webter.global.security.AbuseProtection.LimitExceeded.class)
	ResponseEntity<ApiResponse<Void>> handleRateLimit(com.webter.global.security.AbuseProtection.LimitExceeded e) {
		return ResponseEntity.status(429).header(HttpHeaders.RETRY_AFTER, Long.toString(e.retryAfter()))
			.body(ApiResponse.fail(CommonErrorCode.TOO_MANY_REQUESTS));
	}

	@ExceptionHandler(BusinessException.class)
	ResponseEntity<ApiResponse<?>> handleBusiness(BusinessException e) {
		ErrorCode errorCode = e.getErrorCode();
		log.warn("업무 예외: {}", errorCode.getCode());
		String message = e.getMessage();
		if (e.getData() != null) {
			return ResponseEntity.status(errorCode.getStatus())
				.<ApiResponse<?>>body(new ApiResponse<>(false, errorCode.getCode(), message, e.getData()));
		}
		return ResponseEntity.status(errorCode.getStatus())
			.<ApiResponse<?>>body(message == null || message.equals(errorCode.getMessage()) ? ApiResponse.fail(errorCode)
					: ApiResponse.failWithMessage(errorCode, message));
	}

	// 예상하지 못한 예외. 내부 내용은 응답에 담지 않고 로그에만 남긴다.
	@ExceptionHandler(Exception.class)
	ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception e) {
		Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
		if (e instanceof DataAccessException || cause instanceof SQLException) {
			// SQL 오류 메시지·스택에는 키 값이 들어간다. 원문 대신 진단 코드만 남긴다.
			log.error("DB 처리 실패: type={}, sqlState={}", e.getClass().getSimpleName(),
					cause instanceof SQLException sql ? sql.getSQLState() : "unknown");
		}
		else {
			log.error("처리되지 않은 예외", e);
		}
		ErrorCode errorCode = CommonErrorCode.INTERNAL_SERVER_ERROR;
		return ResponseEntity.status(errorCode.getStatus()).body(ApiResponse.fail(errorCode));
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		Map<String, String> fieldErrors = new LinkedHashMap<>();
		e.getBindingResult().getFieldErrors()
			.forEach(error -> fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage()));
		ErrorCode errorCode = CommonErrorCode.INVALID_INPUT_VALUE;
		// 비속어로 거절한 경우에는 화면이 이유를 그대로 보여 줄 수 있도록 메시지를 최상위에 둔다
		boolean unclean = e.getBindingResult().getFieldErrors().stream().anyMatch(error -> "Clean".equals(error.getCode()));
		if (unclean) {
			return ResponseEntity.status(errorCode.getStatus())
				.body(new ApiResponse<>(false, errorCode.getCode(), com.webter.global.validation.Clean.MESSAGE, fieldErrors));
		}
		return ResponseEntity.status(errorCode.getStatus()).body(ApiResponse.fail(errorCode, fieldErrors));
	}

	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers,
			HttpStatusCode status, WebRequest request) {
		ErrorCode errorCode = Arrays.stream(CommonErrorCode.values())
			.filter(code -> code.getStatus().value() == status.value())
			.findFirst()
			.orElse(status.is5xxServerError() ? CommonErrorCode.INTERNAL_SERVER_ERROR
					: CommonErrorCode.INVALID_INPUT_VALUE);
		return ResponseEntity.status(status).headers(headers).body(ApiResponse.fail(errorCode));
	}

}
