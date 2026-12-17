package com.company.hris.contracts.reports;

import java.util.List;

/**
 * A report ready to show: values are already formatted for display. The same report is available as
 * Excel (typed cells) and PDF with {@code format=xlsx} or {@code format=pdf}.
 *
 * @param totals one value per column (blank where there is no total), or empty when the report has none
 */
public record ReportResponse(String title, List<String> subtitle, List<ReportColumn> columns,
                             List<List<String>> rows, List<String> totals, List<String> notes) {
}
