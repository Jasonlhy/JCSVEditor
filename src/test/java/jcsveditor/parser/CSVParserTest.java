package jcsveditor.parser;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CSVParserTest {

    private static String[][] parseString(String input) throws IOException {
        try (CSVParser parser = new CSVParser(new CSVTokenizer(new BufferedReader(new StringReader(input))))) {
            return parser.parse();
        }
    }

    @Test
    void nonEscapeNoSpace() throws IOException {
        String[][] results = parseString("aaa,bbb");
        assertEquals(1, results.length);
        assertArrayEquals(new String[]{"aaa", "bbb"}, results[0]);
    }

    @Test
    void nonEscapeWithSpace() throws IOException {
        String[][] results = parseString("  aaa  ,  bbb  ");
        assertArrayEquals(new String[]{"  aaa  ", "  bbb  "}, results[0]);
    }

    @Test
    void escapedNoSpace() throws IOException {
        String[][] results = parseString("\"aaa\",\"bbb\"");
        assertArrayEquals(new String[]{"aaa", "bbb"}, results[0]);
    }

    @Test
    void escapedWithSpace() throws IOException {
        String[][] results = parseString("\"aaa   \",\"  bbb  \"");
        assertArrayEquals(new String[]{"aaa   ", "  bbb  "}, results[0]);
    }

    @Test
    void nestedEscapedNoCommas() throws IOException {
        String[][] results = parseString("\"aaa \"\" nested \"\" \",\"bbb\"");
        assertArrayEquals(new String[]{"aaa \" nested \" ", "bbb"}, results[0]);
    }

    @Test
    void nestedEscapedWithCommas() throws IOException {
        String[][] results = parseString("\"aaa \"\" nested , string \"\" \",\"bbb\"");
        assertArrayEquals(new String[]{"aaa \" nested , string \" ", "bbb"}, results[0]);
    }

    @Test
    void lastThreeColumnsEmpty() throws IOException {
        String[][] results = parseString("aaa,,,");
        assertArrayEquals(new String[]{"aaa", "", "", ""}, results[0]);
    }

    @Test
    void middleColumnsEmpty() throws IOException {
        String[][] results = parseString("aaa,,,bbb");
        assertArrayEquals(new String[]{"aaa", "", "", "bbb"}, results[0]);
    }

    @Test
    void randomColumnsEmpty() throws IOException {
        String[][] results = parseString("aaa,,bbb, ,ccc");
        assertArrayEquals(new String[]{"aaa", "", "bbb", " ", "ccc"}, results[0]);
    }

    @Test
    void randomColumnsEscapedEmpty() throws IOException {
        String[][] results = parseString("aaa,,\"bbb\", ,\" \"\"nestedstring\"\"\",,\"ccc\", ddddd");
        assertArrayEquals(new String[]{"aaa", "", "bbb", " ", " \"nestedstring\"", "", "ccc", " ddddd"}, results[0]);
    }

    @Test
    void allColumnsEmpty() throws IOException {
        String[][] results = parseString(",,,");
        assertArrayEquals(new String[]{"", "", "", ""}, results[0]);
    }

    @Test
    void twoConsecutiveLeadingCommas() throws IOException {
        String[][] results = parseString(",,22");
        assertArrayEquals(new String[]{"", "", "22"}, results[0]);
    }

    @Test
    void nonEscapedLastColumnEmpty() throws IOException {
        String[][] results = parseString("123,");
        assertArrayEquals(new String[]{"123", ""}, results[0]);
    }

    @Test
    void escapedLastColumnEmpty() throws IOException {
        String[][] results = parseString("\"123\",");
        assertArrayEquals(new String[]{"123", ""}, results[0]);
    }

    @Test
    void singleNonEscapedValue() throws IOException {
        String[][] results = parseString("123");
        assertArrayEquals(new String[]{"123"}, results[0]);
    }

    @Test
    void singleEscapedValue() throws IOException {
        String[][] results = parseString("\"123\"");
        assertArrayEquals(new String[]{"123"}, results[0]);
    }

    @Test
    void emptyInputReturnsEmptyGrid() throws IOException {
        String[][] results = parseString("");
        assertEquals(0, results.length);
    }

    @Test
    void stripsUtf8Bom() throws IOException {
        String[][] results = parseString("\uFEFFid,name\n001,Alice\n");
        assertEquals(2, results.length);
        assertArrayEquals(new String[]{"id", "name"}, results[0]);
        assertArrayEquals(new String[]{"001", "Alice"}, results[1]);
    }

    @Test
    void handlesAllLineEndingsAndMultilineCells() throws IOException {
        String[][] results = parseString("\"line1\r\nline2\",b\r\nc,d\re,f\n");
        assertEquals(3, results.length);
        assertArrayEquals(new String[]{"line1\nline2", "b"}, results[0]);
        assertArrayEquals(new String[]{"c", "d"}, results[1]);
        assertArrayEquals(new String[]{"e", "f"}, results[2]);
    }

    @Test
    void padsRaggedRowsWithEmptyStrings() throws IOException {
        String[][] results = parseString("a,b\n1,2,3");
        assertEquals(2, results.length);
        assertArrayEquals(new String[]{"a", "b", ""}, results[0]);
        assertArrayEquals(new String[]{"1", "2", "3"}, results[1]);
    }

    @Test
    void readsBundledSampleCsvFiles() throws IOException {
        try (CSVParser bomParser = new CSVParser(Path.of("sample/utf8_bom.csv"), StandardCharsets.UTF_8)) {
            String[][] rows = bomParser.parse();
            assertEquals("aaa", rows[0][0]);
            assertEquals("你好嗎", rows[0][1]);
        }

        try (CSVParser multiParser = new CSVParser(Path.of("sample/utf8_multiple_line.csv"), StandardCharsets.UTF_8)) {
            String[][] rows = multiParser.parse();
            assertEquals("你好嗎\n2017年\n5月", rows[0][0]);
            assertEquals("你在嗎", rows[0][1]);
        }

        try (CSVParser gbkParser = new CSVParser(Path.of("sample/gbk.csv"), Charset.forName("GBK"))) {
            String[][] rows = gbkParser.parse();
            assertEquals(3, rows.length);
            assertEquals("aaa", rows[0][0]);
            assertEquals("你好吗", rows[0][1]);
        }

        try (CSVParser big5Parser = new CSVParser(Path.of("sample/big5.csv"), Charset.forName("Big5"))) {
            String[][] rows = big5Parser.parse();
            assertEquals(3, rows.length);
            assertEquals("aaa", rows[0][0]);
            assertEquals("你好嗎", rows[0][1]);
        }
    }
}
