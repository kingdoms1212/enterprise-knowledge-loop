// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.core.issue.blo;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.ekl.core.issue.IntakeChange;
import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.exception.UnprocessableException;

final class IssueCsv {
    private static final List<String> REQUIRED = List.of("title", "body", "product_code", "received_at");
    private static final List<String> OPTIONAL = List.of("external_id", "urgency_hint");
    private static final int MAX_ROWS = 100;

    private IssueCsv() {}

    static List<IntakeChange.Intake> parse(String csv, UUID department) {
        if (csv == null || csv.length() > 512 * 1024 || csv.indexOf(0) >= 0) throw invalid();
        if (csv.startsWith("\uFEFF")) csv = csv.substring(1);

        var records = readRecords(csv);
        if (records.size() < 2) throw invalid();
        var header = records.getFirst();
        if (!header.containsAll(REQUIRED) || header.stream().distinct().count() != header.size()
                || header.stream().anyMatch(name -> !REQUIRED.contains(name) && !OPTIONAL.contains(name))) {
            throw invalid();
        }

        var inputs = new ArrayList<IntakeChange.Intake>();
        for (var row : records.subList(1, records.size())) {
            if (row.size() != header.size()) throw invalid();
            try {
                inputs.add(new IntakeChange.Intake(value(header, row, "title"), value(header, row, "body"),
                        department, null, value(header, row, "product_code"),
                        OffsetDateTime.parse(value(header, row, "received_at")), "CSV",
                        optional(header, row, "urgency_hint"), optional(header, row, "external_id")));
            } catch (DateTimeParseException failure) {
                throw invalid();
            }
        }
        return inputs;
    }

    private static List<List<String>> readRecords(String csv) {
        var records = new ArrayList<List<String>>();
        var row = new ArrayList<String>();
        var field = new StringBuilder();
        boolean quoted = false;
        boolean closedQuote = false;
        for (int index = 0; index < csv.length(); index++) {
            char c = csv.charAt(index);
            if (quoted) {
                if (c != '"') {
                    field.append(c);
                } else if (index + 1 < csv.length() && csv.charAt(index + 1) == '"') {
                    field.append('"');
                    index++;
                } else {
                    quoted = false;
                    closedQuote = true;
                }
            } else if (c == ',' || c == '\n' || c == '\r') {
                row.add(field.toString());
                if (row.size() > REQUIRED.size() + OPTIONAL.size()) throw invalid();
                field.setLength(0);
                closedQuote = false;
                if (c != ',') {
                    if (c == '\r' && index + 1 < csv.length() && csv.charAt(index + 1) == '\n') index++;
                    records.add(row);
                    if (records.size() > MAX_ROWS + 1) throw invalid();
                    row = new ArrayList<>();
                }
            } else if (closedQuote || (c == '"' && !field.isEmpty())) {
                throw invalid();
            } else if (c == '"') {
                quoted = true;
            } else {
                field.append(c);
            }
        }
        if (quoted) throw invalid();
        if (!row.isEmpty() || !field.isEmpty() || closedQuote) {
            row.add(field.toString());
            if (records.size() > MAX_ROWS) throw invalid();
            records.add(row);
        }
        return records;
    }

    private static String value(List<String> header, List<String> row, String key) {
        return row.get(header.indexOf(key));
    }

    private static String optional(List<String> header, List<String> row, String key) {
        if (!header.contains(key)) return null;
        var value = value(header, row, key);
        return value.isBlank() ? null : value;
    }

    private static BusinessException invalid() {
        return new UnprocessableException();
    }
}
