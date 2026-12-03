package com.webter.domain.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

// CSV 수식 삽입 방지와 인용 규칙
class CreatorCsvCellTests {

	@Test
	void prefixesFormulaStartersAndQuotesSpecialCharacters() {
		assertThat(CreatorReportService.cell("=SUM(A1)")).isEqualTo("'=SUM(A1)");
		assertThat(CreatorReportService.cell("+1")).isEqualTo("'+1");
		assertThat(CreatorReportService.cell("-1+2")).isEqualTo("'-1+2");
		assertThat(CreatorReportService.cell("@cmd")).isEqualTo("'@cmd");
		assertThat(CreatorReportService.cell("\t=1")).isEqualTo("'\t=1");
		assertThat(CreatorReportService.cell("\r=1")).isEqualTo(" =1");
		assertThat(CreatorReportService.cell("a,b")).isEqualTo("\"a,b\"");
		assertThat(CreatorReportService.cell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
		assertThat(CreatorReportService.cell("줄1\n줄2")).isEqualTo("줄1 줄2");
		assertThat(CreatorReportService.cell("=A,\"b\"")).isEqualTo("\"'=A,\"\"b\"\"\"");
		// 숫자는 그대로(음수 변화율 포함), 값이 없으면 빈 칸
		assertThat(CreatorReportService.cell(-12.5)).isEqualTo("-12.5");
		assertThat(CreatorReportService.cell(3L)).isEqualTo("3");
		assertThat(CreatorReportService.cell(null)).isEmpty();
		assertThat(CreatorReportService.cell("미수집")).isEqualTo("미수집");
	}

}
