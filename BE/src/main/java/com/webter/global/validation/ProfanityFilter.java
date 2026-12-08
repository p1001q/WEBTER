package com.webter.global.validation;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 명확한 비속어를 담은 글을 걸러낸다. 단어 목록은 공개 목록(censor-text/profanity-list, Unlicense)의 한국어 항목에서
 * 일상어와 겹치는 항목을 뺀 것이며, 저장소에 단어가 그대로 보이지 않도록 한 줄에 한 단어를 Base64로 두었다
 * (`profanity/words.b64`).
 *
 * 판정은 두 단계다. 공백을 유지한 글에서 2글자 이상 단어가 그대로 들어 있으면 걸리고, 공백·기호를 끼워 넣은 변형은
 * 공백·기호를 뺀 글에서 3글자 이상 단어만 찾는다(짧은 단어까지 찾으면 일상어를 막는다).
 */
@Component
public class ProfanityFilter {

	private static final Pattern INVISIBLE = Pattern.compile("[\\u00AD\\u200B-\\u200F\\u2060\\uFEFF]");

	private static final Pattern NOT_LETTER_OR_DIGIT = Pattern.compile("[^\\p{L}\\p{N}]");

	private final List<String> words;

	private final List<String> longWords;

	public ProfanityFilter() {
		this.words = load();
		this.longWords = words.stream().filter(w -> w.length() >= 3).toList();
	}

	public boolean contains(String text) {
		if (text == null || text.isBlank()) {
			return false;
		}
		String plain = INVISIBLE.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC)).replaceAll("")
			.toLowerCase(Locale.ROOT);
		for (String w : words) {
			if (plain.contains(w)) {
				return true;
			}
		}
		String squeezed = NOT_LETTER_OR_DIGIT.matcher(plain).replaceAll("");
		for (String w : longWords) {
			if (squeezed.contains(w)) {
				return true;
			}
		}
		return false;
	}

	/** 시험에서 목록의 단어를 글에 그대로 쓰지 않고 가져다 쓰기 위한 접근자. */
	List<String> words() {
		return words;
	}

	private static List<String> load() {
		try (InputStream in = new ClassPathResource("profanity/words.b64").getInputStream();
				BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
			return reader.lines()
				.map(String::trim)
				.filter(line -> !line.isEmpty())
				.map(line -> new String(Base64.getDecoder().decode(line), StandardCharsets.UTF_8)
					.toLowerCase(Locale.ROOT))
				.filter(w -> w.length() >= 2)
				.distinct()
				.toList();
		}
		catch (IOException e) {
			throw new UncheckedIOException("비속어 목록을 읽지 못했습니다.", e);
		}
	}

}
