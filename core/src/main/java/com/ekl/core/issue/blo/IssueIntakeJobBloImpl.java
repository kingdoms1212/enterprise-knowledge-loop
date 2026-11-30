// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue.blo;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.regex.Pattern;

import com.ekl.common.support.service.LocalBlobStore;
import com.ekl.core.issue.dao.IssueIntakeJobDao;
import org.springframework.stereotype.Component;

@Component
class IssueIntakeJobBloImpl implements IssueIntakeJobBlo {
    private static final Pattern EMAIL = Pattern.compile(
            "(?<![\\p{L}\\p{N}._%+-])[\\p{L}\\p{N}._%+-]{1,64}@[\\p{L}\\p{N}.-]{1,253}\\.[\\p{L}]{2,63}(?![\\p{L}\\p{N}-])");
    private static final Pattern IDENTIFIER = Pattern.compile("(?<!\\d)\\d{6}[- ]?[1-8]\\d{6}(?!\\d)");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(?:\\+82[-. ]?)?(?:0?1[016789]|0[2-6][1-5]?)[-. ]?\\d{3,4}[-. ]?\\d{4}(?!\\d)");
    private static final Pattern UNRECOGNIZED = Pattern.compile(
            "(?i)[@＠]|[\\p{Cf}\\p{Cc}&&[^\\r\\n\\t]]|\\p{Nd}{7,}|"
                    + "(?:이름|성명|주소|계좌|카드번호|password|address|account number)\\s*[:：]");

    private final LocalBlobStore blobs;
    private final IssueIntakeJobDao dao;

    IssueIntakeJobBloImpl(LocalBlobStore blobs, IssueIntakeJobDao dao) {
        this.blobs = blobs;
        this.dao = dao;
    }

    @Override
    public boolean processNext() {
        var event = dao.lockNext().orElse(null);
        if (event == null) return false;

        var input = dao.lockInput(event).orElse(null);
        if (input == null) {
            dao.finish(event, "FAILED", "VOICE_INPUT_UNAVAILABLE");
            return true;
        }

        String body;
        try {
            var bytes = blobs.read(input.blob(), 400_000);
            if (!MessageDigest.isEqual(input.hash(), LocalBlobStore.sha256(bytes))) {
                throw new IOException("VOC blob checksum disagrees");
            }
            body = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (IOException | IllegalArgumentException failure) {
            dao.quarantine(event, "FAILED");
            dao.finish(event, "FAILED", "VOICE_BLOB_INVALID");
            return true;
        }

        var cleanTitle = redact(input.title());
        var cleanBody = redact(body);
        if (UNRECOGNIZED.matcher(cleanTitle).find() || UNRECOGNIZED.matcher(cleanBody).find()) {
            dao.quarantine(event, "REVIEW_REQUIRED");
            dao.finish(event, "FAILED", "VOICE_REVIEW_REQUIRED");
            return true;
        }

        // The dummy receives only sanitized text and returns fixed workflow codes.
        String text = (cleanTitle + " " + cleanBody).toLowerCase(Locale.ROOT);
        String type = "INQUIRY";
        if (text.contains("불만") || text.contains("complaint")) type = "COMPLAINT";
        else if (text.contains("제안") || text.contains("proposal")) type = "PROPOSAL";
        else if (text.contains("요청") || text.contains("request")) type = "REQUEST";
        String urgency = switch (input.urgency() == null ? "" : input.urgency()) {
            case "HIGH" -> "HIGH";
            case "URGENT" -> "URGENT";
            default -> "NORMAL";
        };
        dao.cleaned(event, cleanTitle, cleanBody, type, urgency, input.department());
        dao.finish(event, "SUCCEEDED", null);
        return true;
    }

    private String redact(String text) {
        var clean = EMAIL.matcher(text).replaceAll("[이메일]");
        clean = IDENTIFIER.matcher(clean).replaceAll("[식별번호]");
        return PHONE.matcher(clean).replaceAll("[전화번호]");
    }
}
