package com.webter.domain.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 공개 아이디 변경 이력. 회원은 불변 ID로 가리킨다. */
@Getter
@Entity
@Table(name = "username_changes")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UsernameChange {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "change_id")
	private Long id;

	@Column(name = "user_id", nullable = false)
	private UUID userId;

	@Column(name = "old_username", nullable = false, length = 30)
	private String oldUsername;

	@Column(name = "new_username", nullable = false, length = 30)
	private String newUsername;

	@Column(name = "changed_at", nullable = false)
	private Instant changedAt;

	public UsernameChange(UUID userId, String oldUsername, String newUsername, Instant changedAt) {
		this.userId = userId;
		this.oldUsername = oldUsername;
		this.newUsername = newUsername;
		this.changedAt = changedAt;
	}

}
