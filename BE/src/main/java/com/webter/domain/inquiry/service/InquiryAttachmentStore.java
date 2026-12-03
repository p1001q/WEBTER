package com.webter.domain.inquiry.service;

import com.webter.domain.inquiry.dto.InquiryDto.AttachmentView;
import com.webter.domain.inquiry.exception.InquiryErrorCode;
import com.webter.domain.upload.config.ImageStorageProperties;
import com.webter.domain.upload.exception.UploadErrorCode;
import com.webter.domain.upload.service.ImageUploadService;
import com.webter.domain.upload.service.ImageVerifier;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * 비공개 문의 첨부 보관(AUD-06). 공개 이미지 경로(uploads/)와 분리된 private/inquiries/ 아래에 서버가 직접 올리고, 브라우저에는
 * 저장소 주소나 서명 주소를 주지 않는다. 읽기는 인증·권한 검사를 통과한 요청에만 서버가 바이트를 내려준다. 파일 형식은 클라이언트가
 * 보낸 Content-Type이 아니라 실제 파일 내용(JPG·PNG·WebP 시그니처)으로 판정한다.
 *
 * <p>
 * 문의에 연결되지 않은 임시본, 취소·탈퇴로 연결이 끊긴 파일은 하루 뒤 정리 작업이 저장소 객체와 행을 함께 지운다. 이 서버는 해당
 * 경로를 CDN·공개 주소로 노출하지 않으며, 저장소 쪽 공개 읽기 차단은 인프라 설정으로 확인해야 한다.
 * </p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InquiryAttachmentStore {

	public static final int DAILY_UPLOADS = 10;

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	private final JdbcClient jdbc;

	private final ObjectProvider<S3Client> clients;

	private final ImageStorageProperties storage;

	private final TransactionTemplate tx;

	@Transactional
	public AttachmentView upload(UUID me, MultipartFile file) {
		S3Client s3 = clients.getIfAvailable();
		if (!storage.enabled() || s3 == null) {
			throw new BusinessException(UploadErrorCode.UPLOAD_DISABLED);
		}
		if (file == null || file.isEmpty()) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		if (file.getSize() > ImageUploadService.MAX_BYTES) {
			throw new BusinessException(UploadErrorCode.UPLOAD_TOO_LARGE);
		}
		byte[] bytes;
		try {
			bytes = file.getBytes();
		}
		catch (IOException ex) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		byte[] head = Arrays.copyOf(bytes, Math.min(bytes.length, 16));
		if (!ImageVerifier.looksLikeImage(head)) {
			throw new BusinessException(UploadErrorCode.UPLOAD_NOT_AN_IMAGE);
		}
		String type = (head[0] & 0xFF) == 0xFF ? "image/jpeg" : (head[0] & 0xFF) == 0x89 ? "image/png" : "image/webp";
		String ext = type.equals("image/jpeg") ? "jpg" : type.equals("image/png") ? "png" : "webp";
		// 회원 행을 잠가 하루 업로드 수 판정을 직렬화한다
		jdbc.sql("SELECT user_id FROM users WHERE user_id = :u FOR NO KEY UPDATE")
			.param("u", me)
			.query(UUID.class)
			.optional()
			.orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
		long today = jdbc.sql("""
				SELECT count(*) FROM inquiry_attachments WHERE uploader_id = :u AND created_at >= :start""")
			.param("u", me)
			.param("start", LocalDate.now(KST).atStartOfDay(KST).toOffsetDateTime())
			.query(Long.class)
			.single();
		if (today >= DAILY_UPLOADS) {
			throw new BusinessException(InquiryErrorCode.UPLOAD_LIMIT);
		}
		LocalDate day = LocalDate.now(KST);
		String key = "private/inquiries/%d/%02d/%s.%s".formatted(day.getYear(), day.getMonthValue(), UUID.randomUUID(),
				ext);
		try {
			s3.putObject(PutObjectRequest.builder()
				.bucket(storage.bucket())
				.key(key)
				.contentType(type)
				.cacheControl("private, no-store")
				.build(), RequestBody.fromBytes(bytes));
		}
		catch (RuntimeException ex) {
			throw new BusinessException(UploadErrorCode.UPLOAD_DISABLED);
		}
		long id = jdbc.sql("""
				INSERT INTO inquiry_attachments (uploader_id, object_key, content_type, size_bytes)
				VALUES (:u, :k, :t, :s) RETURNING attachment_id""")
			.param("u", me)
			.param("k", key)
			.param("t", type)
			.param("s", bytes.length)
			.query(Long.class)
			.single();
		return new AttachmentView(String.valueOf(id), type, bytes.length);
	}

	public record Content(byte[] bytes, String contentType, String filename) {
	}

	/** 권한 검사를 통과한 뒤 호출한다. 문의에 연결된 첨부만 읽는다. */
	public Content read(long inquiryId, long attachmentId) {
		var row = jdbc.sql("""
				SELECT object_key, content_type FROM inquiry_attachments WHERE attachment_id = :a AND inquiry_id = :i""")
			.param("a", attachmentId)
			.param("i", inquiryId)
			.query((rs, i) -> new String[] { rs.getString(1), rs.getString(2) })
			.optional()
			.orElseThrow(() -> new BusinessException(InquiryErrorCode.NOT_FOUND));
		S3Client s3 = clients.getIfAvailable();
		if (s3 == null) {
			throw new BusinessException(UploadErrorCode.UPLOAD_DISABLED);
		}
		try {
			byte[] bytes = s3.getObjectAsBytes(GetObjectRequest.builder().bucket(storage.bucket()).key(row[0]).build())
				.asByteArray();
			String ext = row[0].substring(row[0].lastIndexOf('.') + 1);
			return new Content(bytes, row[1], "attachment-" + attachmentId + "." + ext);
		}
		catch (RuntimeException ex) {
			throw new BusinessException(InquiryErrorCode.NOT_FOUND);
		}
	}

	public List<AttachmentView> list(long inquiryId) {
		return jdbc.sql("SELECT attachment_id, content_type, size_bytes FROM inquiry_attachments WHERE inquiry_id = :i ORDER BY attachment_id")
			.param("i", inquiryId)
			.query((rs, i) -> new AttachmentView(rs.getString(1), rs.getString(2), rs.getLong(3)))
			.list();
	}

	/** 연결되지 않은 지 하루가 지난 첨부(임시본·취소·탈퇴로 끊긴 파일)를 저장소와 DB에서 지운다. */
	@Scheduled(fixedDelayString = "${app.inquiry.cleanup-delay-ms:3600000}",
			initialDelayString = "${app.inquiry.cleanup-delay-ms:3600000}")
	public void cleanup() {
		cleanupOrphans();
	}

	/** 정리한 건수를 돌려준다(시험용으로 열어 둔다). */
	public int cleanupOrphans() {
		S3Client s3 = clients.getIfAvailable();
		if (s3 == null) {
			return 0;
		}
		List<String[]> orphans = tx.execute(status -> jdbc.sql("""
				SELECT attachment_id, object_key FROM inquiry_attachments
				WHERE inquiry_id IS NULL AND created_at < now() - interval '1 day'
				ORDER BY created_at LIMIT 100 FOR UPDATE SKIP LOCKED""")
			.query((rs, i) -> new String[] { rs.getString(1), rs.getString(2) })
			.list());
		int cleaned = 0;
		for (String[] row : orphans == null ? List.<String[]>of() : orphans) {
			try {
				s3.deleteObject(DeleteObjectRequest.builder().bucket(storage.bucket()).key(row[1]).build());
				jdbc.sql("DELETE FROM inquiry_attachments WHERE attachment_id = :a AND inquiry_id IS NULL")
					.param("a", Long.parseLong(row[0]))
					.update();
				cleaned++;
			}
			catch (RuntimeException ex) {
				log.warn("문의 첨부 정리 미완료: type={}", ex.getClass().getSimpleName());
				break;
			}
		}
		return cleaned;
	}

}
