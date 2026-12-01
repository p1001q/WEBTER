package com.webter.domain.webservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.webter.domain.webservice.service.SearchExpressions;
import org.junit.jupiter.api.Test;

// 검색어의 표현을 카테고리로 연결하는 규칙(외부 호출 없음)
class SearchExpressionsTests {

	@Test
	void expressionInsideQueryIsMatchedIgnoringCaseAndSpaces() {
		assertThat(SearchExpressions.categoriesFor("엑셀")).containsExactly("TOOLS");
		assertThat(SearchExpressions.categoriesFor("Excel")).containsExactly("TOOLS");
		assertThat(SearchExpressions.categoriesFor("엑셀 같은 것")).containsExactly("TOOLS");
		assertThat(SearchExpressions.categoriesFor("심심풀이")).containsExactly("PLAY");
		assertThat(SearchExpressions.categoriesFor("킬링 타임")).containsExactly("PLAY");
		assertThat(SearchExpressions.categoriesFor("놀만한 것")).containsExactly("PLAY");
		assertThat(SearchExpressions.categoriesFor("공부에 도움 될만한 것")).containsExactly("LEARNING");
	}

	@Test
	void severalCategoriesFollowCategoryOrder() {
		assertThat(SearchExpressions.categoriesFor("영어 게임")).containsExactly("PLAY", "LEARNING");
	}

	@Test
	void shortLatinExpressionsMatchOnlyWholeWords() {
		assertThat(SearchExpressions.categoriesFor("AI")).containsExactly("TOOLS");
		assertThat(SearchExpressions.categoriesFor("ai로 요약")).containsExactly("TOOLS");
		assertThat(SearchExpressions.categoriesFor("pdf 합치기")).containsExactly("TOOLS");
		assertThat(SearchExpressions.categoriesFor("api 테스트")).containsExactly("ETC");
		assertThat(SearchExpressions.categoriesFor("email")).isEmpty();
		assertThat(SearchExpressions.categoriesFor("rapid")).isEmpty();
		assertThat(SearchExpressions.categoriesFor("snsd")).isEmpty();
	}

	@Test
	void unrelatedOrEmptyQueryMapsToNothing() {
		assertThat(SearchExpressions.categoriesFor("냉장고")).isEmpty();
		assertThat(SearchExpressions.categoriesFor("  ")).isEmpty();
		assertThat(SearchExpressions.categoriesFor(null)).isEmpty();
	}

}
