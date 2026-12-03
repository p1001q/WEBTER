package com.webter.domain.notification.service;

import com.webter.domain.notification.entity.Notification;
import com.webter.domain.notification.entity.NotificationType;
import java.util.UUID;

/**
 * 알림을 눌렀을 때 대상 화면에 지금도 접근할 수 있는지 서버가 최신 상태로 판단하는 확장점(정책 Q108).
 * 알림이 만들어진 뒤 대상이 비공개·삭제되거나 수신자의 권한이 바뀔 수 있으므로 저장 시점의 판단을 믿지 않는다.
 * 소통터·공지·건의 기능은 자기 종류에 대한 구현을 빈으로 등록한다. 선택형 종류에 구현이 없으면 접근 불가로 답한다.
 */
public interface NotificationTargetAccess {

	boolean supports(NotificationType type);

	boolean canAccess(Notification notification, UUID viewerId);

}
