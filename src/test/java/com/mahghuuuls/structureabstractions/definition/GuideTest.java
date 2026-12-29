package com.mahghuuuls.structureabstractions.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The guide for people without code names every setting of a structure file as the library reads it. */
class GuideTest {

    private static final String TABLE = "| Setting | Value | What it does |";

    @Test
    void theTableOfSettingsIsThatOfTheReader() throws IOException {
        List<String> lines = Files.readAllLines(Paths.get("docs/structures-without-code.md"), StandardCharsets.UTF_8);
        List<String> written = new ArrayList<>();
        for (int i = lines.indexOf(TABLE) + 2; lines.get(i).startsWith("|"); i++) {
            String[] cells = lines.get(i).split("\\|", -1);
            assertEquals(5, cells.length, lines.get(i));
            assertTrue(cells[3].trim().endsWith("."), lines.get(i));
            written.add(cells[1].trim() + " " + cells[2].trim());
        }
        List<String> read = new ArrayList<>();
        for (SettingTable.Row row : SettingTable.rows()) {
            read.add("`" + row.name + "` " + row.form);
        }
        read.add("`" + StructureFileReader.LOOT_NAME + "` " + SettingTable.LOOT_FORM);
        assertEquals(String.join("\n", read), String.join("\n", written));
    }
}
