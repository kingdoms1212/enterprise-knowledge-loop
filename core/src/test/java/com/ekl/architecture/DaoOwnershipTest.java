// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유를 구조 시험으로 고정: 한 표는 DAO 하나만 쓰고, 조회 DAO는 쓰지 않음
package com.ekl.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * 표 소유 규칙(소스에서 읽음). DAO는 표를 가진 DAO(BaseDao·AppendOnlyDao, 또는 @OwnsTables로 선언한 예외 DAO)와
 * 여러 표를 읽기만 하는 QueryDao로 나뉜다. 한 표는 DAO 하나만 선언하고, insert·update·delete는 그 DAO에만 있으며,
 * QueryDao에는 쓰기와 배타 잠금(for update)이 없다(공유 잠금 for share는 읽기라 허용). 서버 시작 때 TableCatalog도 같은 표를 두 DAO가 선언하면 멈춘다.
 */
class DaoOwnershipTest {
    private static final Path SOURCES = Path.of("src/main/java");
    private static final Pattern KIND = Pattern.compile("\\bclass \\w+\\s+extends\\s+(BaseDao|AppendOnlyDao|QueryDao)\\b");
    private static final Pattern MAIN_TABLE = Pattern.compile("Table\\.of\\(\"([a-z_]+\\.[a-z_]+)\"");
    private static final Pattern OWNS = Pattern.compile("\\.owns\\(([^)]*)\\)");
    private static final Pattern DECLARED = Pattern.compile("@OwnsTables\\(\\{?([^)}]*)\\}?\\)");
    private static final Pattern QUOTED = Pattern.compile("\"([a-z_]+\\.[a-z_]+)\"");
    private static final Pattern WRITE = Pattern.compile(
            "(?i)\\b(?:insert\\s+into|update|delete\\s+from|merge\\s+into)\\s+([a-z_]+\\.[a-z_]+)\\b");
    private static final Pattern LOCK = Pattern.compile("(?i)\\bfor\\s+(?:no\\s+key\\s+)?update\\b");

    private static final List<Dao> DAOS = new ArrayList<>();

    record Dao(String name, String kind, Set<String> owned, Set<String> written, boolean locks) {
    }

    @BeforeAll
    static void scan() throws IOException {
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (var file : files.filter(path -> path.toString().endsWith("DaoImpl.java")).sorted().toList()) {
                var source = Files.readString(file, StandardCharsets.UTF_8);
                var kind = KIND.matcher(source);
                var owned = new LinkedHashSet<String>();
                quoted(MAIN_TABLE, source, owned, false);
                quoted(OWNS, source, owned, true);
                quoted(DECLARED, source, owned, true);
                var written = new TreeSet<String>();
                var write = WRITE.matcher(source);
                while (write.find()) written.add(write.group(1).toLowerCase());
                DAOS.add(new Dao(file.getFileName().toString().replace(".java", ""),
                        kind.find() ? kind.group(1) : "none", owned, written, LOCK.matcher(source).find()));
            }
        }
        assertThat(DAOS).as("DAO sources under " + SOURCES.toAbsolutePath()).isNotEmpty();
    }

    private static void quoted(Pattern pattern, String source, Set<String> into, boolean list) {
        var found = pattern.matcher(source);
        while (found.find()) {
            if (!list) {
                into.add(found.group(1));
                continue;
            }
            var names = QUOTED.matcher(found.group(1));
            while (names.find()) into.add(names.group(1));
        }
    }

    @Test
    void everyWriteIsInTheOwnerOfTheTable() {
        var found = new TreeSet<String>();
        for (var dao : DAOS) {
            for (var table : dao.written()) {
                if (!dao.owned().contains(table)) found.add(dao.name() + " writes " + table + owner(table));
            }
        }
        assertThat(found).as("insert/update/delete outside the owner DAO").isEmpty();
    }

    @Test
    void aTableHasOneOwner() {
        var owners = new TreeMap<String, List<String>>();
        for (var dao : DAOS) {
            for (var table : dao.owned()) owners.computeIfAbsent(table, key -> new ArrayList<>()).add(dao.name());
        }
        var shared = new TreeMap<String, List<String>>();
        owners.forEach((table, daos) -> {
            if (daos.size() > 1) shared.put(table, daos);
        });
        assertThat(shared).as("tables declared by more than one DAO").isEmpty();
    }

    @Test
    void queryDaosOnlyRead() {
        var found = new TreeSet<String>();
        for (var dao : DAOS) {
            if (!dao.kind().equals("QueryDao")) continue;
            if (!dao.owned().isEmpty()) found.add(dao.name() + " declares " + dao.owned());
            if (!dao.written().isEmpty()) found.add(dao.name() + " writes " + dao.written());
            if (dao.locks()) found.add(dao.name() + " locks rows (for update)");
        }
        assertThat(found).as("QueryDao with a write, a lock or a table").isEmpty();
    }

    @Test
    void daosOutsideTheBaseDeclareWhatTheyOwn() {
        var found = new TreeSet<String>();
        for (var dao : DAOS) {
            if (dao.kind().equals("none") && !dao.written().isEmpty() && dao.owned().isEmpty()) {
                found.add(dao.name() + " writes " + dao.written() + " without @OwnsTables");
            }
        }
        assertThat(found).isEmpty();
    }

    /** For the report: kinds and owned tables. */
    @Test
    void summary() {
        var kinds = new TreeMap<String, Integer>();
        DAOS.forEach(dao -> kinds.merge(dao.kind(), 1, Integer::sum));
        int owned = DAOS.stream().mapToInt(dao -> dao.owned().size()).sum();
        System.out.println("OWNERSHIP|" + kinds + "|tables owned " + owned);
        assertThat(Map.copyOf(kinds)).isNotEmpty();
    }

    private static String owner(String table) {
        var names = DAOS.stream().filter(dao -> dao.owned().contains(table)).map(Dao::name).toList();
        return names.isEmpty() ? " (no owner)" : " (owner " + String.join(", ", names) + ")";
    }
}
