package com.bms;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.bms.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code docs/DIAGRAMS.md} is drawn by hand; this keeps it true to the schema
 * Flyway leaves and to the packages the backend has (BM-39).
 */
class DiagramsTest extends AbstractIntegrationTest {

    private static final Path DIAGRAMS = Path.of("../docs/DIAGRAMS.md");
    private static final Path SOURCES = Path.of("src/main/java/com/bms");

    private static final Pattern ER_BLOCK = Pattern.compile("(?s)```mermaid\nerDiagram\n.*?\n```");
    private static final Pattern TABLE = Pattern.compile("(?m)^ {4}([A-Z_]+) \\{$");
    private static final Pattern RELATION = Pattern.compile("(?m)^ {4}([A-Z_]+) (\\|\\||\\|o)--o\\{ ([A-Z_]+) : (\\w+)$");
    private static final Pattern PACKAGE_ROW = Pattern.compile("(?m)^\\| `([a-z0-9.]+)` \\|");

    @Autowired
    private JdbcTemplate jdbc;

    /** Every table but Flyway's own bookkeeping. */
    @Test
    void theDiagramDrawsEveryTableAndNoOther() throws IOException {
        Set<String> drawn = matches(TABLE, erDiagram(), m -> m.group(1).toLowerCase());

        Set<String> tables = Set.copyOf(jdbc.queryForList("""
                select table_name from information_schema.tables
                where table_schema = 'public' and table_type = 'BASE TABLE'
                  and table_name <> 'flyway_schema_history'
                """, String.class));

        assertThat(drawn).isEqualTo(tables);
    }

    /** A relation is its parent, child and key column, and whether the key may be null ({@code |o}). */
    @Test
    void theDiagramDrawsEveryForeignKeyAndNoOther() throws IOException {
        Set<Relation> drawn = matches(RELATION, erDiagram(), m -> new Relation(
                m.group(1).toLowerCase(), m.group(3).toLowerCase(), m.group(4), m.group(2).equals("|o")));

        Set<Relation> keys = Set.copyOf(jdbc.query("""
                select parent.table_name as parent, child.table_name as child,
                       child.column_name as column_name, col.is_nullable = 'YES' as nullable
                from information_schema.referential_constraints ref
                join information_schema.key_column_usage child
                  on child.constraint_name = ref.constraint_name and child.table_schema = ref.constraint_schema
                join information_schema.key_column_usage parent
                  on parent.constraint_name = ref.unique_constraint_name
                 and parent.table_schema = ref.unique_constraint_schema
                 and parent.ordinal_position = child.position_in_unique_constraint
                join information_schema.columns col
                  on col.table_schema = child.table_schema and col.table_name = child.table_name
                 and col.column_name = child.column_name
                where ref.constraint_schema = 'public'
                """, (row, n) -> new Relation(row.getString("parent"), row.getString("child"),
                row.getString("column_name"), row.getBoolean("nullable"))));

        assertThat(drawn).isEqualTo(keys);
    }

    /** Every package but a feature's {@code dto} has its row in section 2's package table. */
    @Test
    void theBackendSectionIndexesEveryPackageAndNoOther() throws IOException {
        Set<String> indexed = matches(PACKAGE_ROW, section("## 2. ", "## 3. "), m -> m.group(1));

        Set<String> packages;
        try (Stream<Path> folders = Files.walk(SOURCES)) {
            packages = folders.filter(Files::isDirectory)
                    .filter(folder -> !folder.equals(SOURCES) && !folder.endsWith("dto"))
                    .map(folder -> SOURCES.relativize(folder).toString().replace(File.separatorChar, '.'))
                    .collect(Collectors.toSet());
        }

        assertThat(indexed).isEqualTo(packages);
    }

    private record Relation(String parent, String child, String column, boolean nullable) {
    }

    /** Every {@code erDiagram} block, joined. */
    private static String erDiagram() throws IOException {
        return ER_BLOCK.matcher(Files.readString(DIAGRAMS)).results()
                .map(MatchResult::group)
                .collect(Collectors.joining("\n"));
    }

    private static String section(String heading, String next) throws IOException {
        String text = Files.readString(DIAGRAMS);
        int start = text.indexOf("\n" + heading);
        return text.substring(start, text.indexOf("\n" + next, start));
    }

    private static <T> Set<T> matches(Pattern pattern, String text, Function<MatchResult, T> value) {
        return pattern.matcher(text).results().map(value).collect(Collectors.toSet());
    }
}
