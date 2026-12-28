// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S071] 2026-12-28 VOC 분류 제안(유형·긴급도·메인 부서·관련 부서·참고 자료)을 로컬 LLM으로
// [S072] 2026-12-28 부서 후보에 하는 일 설명
package com.ekl.core.ai;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * VOC triage suggestion served by the AI service. Core sends the cleaned text, the organization's departments and the
 * references it already chose by permission, each under a short key (d1, r1); the AI service never searches and
 * answers with keys only. A key that was not sent is dropped here too, so a suggestion can never name anything else.
 */
public interface TriagePort {
    Suggestion triage(String promptVersionId, String title, String text, List<Candidate> departments,
                      List<Candidate> references);

    /** A candidate under its key. A department may carry what it does (iam.departments.duty, S072); null is not sent. */
    record Candidate(String key, String name,
                     @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                     String description) {
        public Candidate(String key, String name) {
            this(key, name, null);
        }

        /** The department at this position (1-based) as d1, d2 …; name and duty cut to what the AI service accepts. */
        public static Candidate department(int position, String name, String duty) {
            return new Candidate("d" + position, cut(name, 200), duty == null || duty.isBlank() ? null : cut(duty.strip(), 300));
        }

        private static String cut(String value, int length) {
            return value.length() <= length ? value : value.substring(0, length);
        }
    }

    record Suggestion(String mode, String model, @JsonProperty("prompt_version_id") String promptVersionId,
                      String type, String urgency, @JsonProperty("primary_department") String primaryDepartment,
                      @JsonProperty("related_departments") List<String> relatedDepartments, List<String> references,
                      String reason, List<String> flags) {
    }
}
