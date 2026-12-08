package com.webter.domain.ai.fetch;

import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/** 가져온 자료. truncated는 크기 제한에서 잘렸다는 뜻이다(텍스트류는 앞부분만 쓴다). */
public record FetchedResource(URI finalUri, String contentType, byte[] body, boolean truncated) {

	public String text() {
		Charset charset = StandardCharsets.UTF_8;
		int idx = contentType.toLowerCase().indexOf("charset=");
		if (idx >= 0) {
			try {
				charset = Charset.forName(contentType.substring(idx + 8).replace("\"", "").split(";")[0].trim());
			}
			catch (RuntimeException ignored) {
				// 알 수 없는 문자셋은 UTF-8로 읽는다
			}
		}
		return new String(body, charset);
	}

}
