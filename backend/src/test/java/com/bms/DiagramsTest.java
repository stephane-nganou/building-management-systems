package com.bms;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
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

    /** Flyway's own bookkeeping, not part of the model. */
    private static final String FLYWAY_HISTORY = "flyway_schema_history";

    private static final String ER_OPENING = "```mermaid\nerDiagram\n";
    private static final Pattern TABLE = Pattern.compile("(?m)^ {4}([A-Z_]+) \\{$");
    private static final Pattern RELATION = Pattern.compile("(?m)^ {4}([A-Z_]+) (\\|\\||\\|o)--o\\{ ([A-Z_]+) : (\\w+)$");
    private static final Pattern PACKAGE_ROW = Pattern.compile("(?m)^\\| `([a-z0-9.]+)` \\|");

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void theDiagramDrawsEveryTableAndNoOther() throws IOException {
        Set<String> drawn = matches(TABLE, erDiagram(), m -> m.group(1).toLowerCase());

        Set<String> tables = new TreeSet<>(jdbc.queryForList("""
                select table_name from information_schema.tables
                where table_schema = 'public' and table_type = 'BASE TABLE'
                """, String.class));
        tables.remove(FLYWAY_HISTORY);

        assertThat(drawn).isEqualTo(tables);
    }

    /** A relation is its parent, child and key column, and whether the key may be null ({@code |o}). */
    @Test
    void theDiagramDrawsEveryForeignKeyAndNoOther() throws IOException {
        Set<String> drawn = matches(RELATION, erDiagram(), m -> relation(
                m.group(1), m.group(3), m.group(4), m.group(2).equals("|o")));

        Set<String> keys = new TreeSet<>(jdbc.query("""
                select parent.table_name as parent, child.table_name as child,
                       child.column_name as column_name, col.is_nullable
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
                """, (row, n) -> relation(row.getString("parent"), row.getString("child"),
                row.getString("column_name"), row.getString("is_nullable").equals("YES"))));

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
                    .map(folder -> SOURCES.relativize(folder).toString().replace('/', '.'))
                    .collect(Collectors.toCollection(TreeSet::new));
        }

        assertThat(indexed).isEqualTo(packages);
    }

    private static String relation(String parent, String child, String column, boolean nullable) {
        return "%s %s %s %s".formatted(parent.toLowerCase(), child.toLowerCase(), column,
                nullable ? "nullable" : "required");
    }

    /** Every {@code erDiagram} block, joined. */
    private static String erDiagram() throws IOException {
        String text = Files.readString(DIAGRAMS);
        StringBuilder blocks = new StringBuilder();
        for (int start = text.indexOf(ER_OPENING); start >= 0; start = text.indexOf(ER_OPENING, start + 1)) {
            blocks.append(text, start, text.indexOf("\n```", start + 1));
        }
        return blocks.toString();
    }

    private static String section(String heading, String next) throws IOException {
        String text = Files.readString(DIAGRAMS);
        int start = text.indexOf("\n" + heading);
        return text.substring(start, text.indexOf("\n" + next, start));
    }

    private static Set<String> matches(Pattern pattern, String text,
                                       Function<Matcher, String> value) {
        Set<String> found = new TreeSet<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            found.add(value.apply(matcher));
        }
        return found;
    }
}
