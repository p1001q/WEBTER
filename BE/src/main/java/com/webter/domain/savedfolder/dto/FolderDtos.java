package com.webter.domain.savedfolder.dto;

import com.webter.domain.collection.dto.CollectionDtos.Detail;
import java.time.Instant;
import java.util.List;

/** 개인 저장 폴더 응답 모양 모음. 전체·미분류는 시스템 목록이라 폴더 트리에 넣지 않고 수만 준다. */
public final class FolderDtos {

	private FolderDtos() {
	}

	public record Folder(String id, String name, int depth, int position, long serviceCount, List<Folder> children) {
	}

	public record Overview(List<Folder> folders, long totalSaved, long unclassified, long folderCount, int folderLimit,
			int maxDepth, int nameMax) {
	}

	/** 저장한 서비스. 비공개된 서비스도 이름·상태만으로 보이게 해 저장 해제를 할 수 있다. */
	public record Item(String serviceId, Instant savedAt, String name, String visibility, List<String> folderIds,
			int position) {
	}

	public record Impact(long descendantFolderCount, long serviceLinkCount) {
	}

	/** 컬렉션 복사 사전 점검. violations가 비어 있어야 복사할 수 있다. */
	public record CopyPreview(long includedServiceCount, long excludedPrivateCount, long duplicateCount, long nodeCount,
			int depth, long personalCollectionCount, int personalCollectionLimit, int itemLimit, int nodeLimit,
			List<String> violations, boolean canCopy) {
	}

	public record CopyResult(Detail collection, CopyPreview report) {
	}

}
