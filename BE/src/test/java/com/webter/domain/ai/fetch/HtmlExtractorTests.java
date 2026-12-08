package com.webter.domain.ai.fetch;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import org.junit.jupiter.api.Test;

class HtmlExtractorTests {

	static final URI BASE = URI.create("https://app.example.test/path/");

	@Test
	void readsTitleMetaImagesHeadingsAndVisibleTextOnly() {
		String html = """
				<html><head><title> 타이머 &amp; 집중 </title>
				<meta name="Description" content='집중을 돕는 &quot;타이머&quot;'>
				<meta property=og:title content=OGTitle>
				<meta property="og:image" content="../img/og.png">
				<meta name="twitter:image" content="https://cdn.example.test/t.png">
				<meta property="og:image" content="javascript:alert(1)">
				<meta property="og:image" content="//cdn2.example.test/p.png">
				<style>.a{color:red}</style><script>var secret = 1;</script></head>
				<body><!-- 숨김 주석 --><h1>메인 <b>제목</b></h1><noscript>무시</noscript><p>본문&nbsp;내용</p></body></html>""";
		var page = HtmlExtractor.extract(html, BASE, 1000);
		assertThat(page.title()).isEqualTo("타이머 & 집중");
		assertThat(page.description()).isEqualTo("집중을 돕는 \"타이머\"");
		assertThat(page.ogTitle()).isEqualTo("OGTitle");
		assertThat(page.imageUrls()).containsExactly("https://app.example.test/img/og.png",
				"https://cdn.example.test/t.png", "https://cdn2.example.test/p.png");
		assertThat(page.headings()).containsExactly("메인 제목");
		assertThat(page.text()).contains("본문 내용").doesNotContain("secret").doesNotContain("숨김").doesNotContain("무시");
	}

	@Test
	void capsTextLength() {
		var page = HtmlExtractor.extract("<p>" + "가".repeat(5000) + "</p>", BASE, 100);
		assertThat(page.text()).hasSize(100);
	}

}
