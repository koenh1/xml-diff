package com.wolterskluwer.wkbe.xmldiff;

import com.wolterskluwer.wkbe.xmldiff.engine.EventDiffEngine;
import com.wolterskluwer.wkbe.xmldiff.format.HtmlDiffFormatter;
import com.wolterskluwer.wkbe.xmldiff.model.EditOperation;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Approval-style tests that diff subsequent pairs of XML files from
 * {@code src/test/resources/input/}, grouped by a shared prefix before
 * the first '-'. The resulting HTML is compared against expected files
 * stored in {@code src/test/resources/expected/}.
 * <p>
 * If an expected file does not yet exist, the test writes it and then
 * fails, prompting a review of the new baseline.
 */
class ApprovalDiffTest {

    private static final String INPUT_DIR = "/input/";
    private static final Path EXPECTED_DIR = Paths.get("src/test/resources/expected");

    @TestFactory
    Stream<DynamicTest> diffSubsequentPairs() {
        // Discover input files grouped by prefix
        Map<String, List<String>> groups = discoverGroups();

        List<DynamicTest> tests = new ArrayList<>();

        for (Map.Entry<String, List<String>> entry : groups.entrySet()) {
            List<String> files = entry.getValue();
            files.sort(Comparator.naturalOrder());

            for (int i = 0; i < files.size() - 1; i++) {
                String oldFile = files.get(i);
                String newFile = files.get(i + 1);
                String oldName = stripExtension(oldFile);
                String newName = stripExtension(newFile);
                String testName = oldName + "_vs_" + newName;

                tests.add(DynamicTest.dynamicTest(testName, () -> {
                    String oldXml = readResource(INPUT_DIR + oldFile);
                    String newXml = readResource(INPUT_DIR + newFile);

                    EventDiffEngine engine = new EventDiffEngine();
                    List<EditOperation> ops = engine.diff(oldXml, newXml);
                    String actualHtml = new HtmlDiffFormatter().format(ops);

                    Path expectedPath = EXPECTED_DIR.resolve(testName + ".html");

                    if (!Files.exists(expectedPath)) {
                        // Write initial baseline
                        Files.createDirectories(expectedPath.getParent());
                        Files.writeString(expectedPath, actualHtml, StandardCharsets.UTF_8);
                        throw new AssertionError(
                                "Expected file did not exist. Wrote initial baseline to: "
                                        + expectedPath.toAbsolutePath()
                                        + "\nReview and re-run to approve.");
                    }

                    String expectedHtml = Files.readString(expectedPath, StandardCharsets.UTF_8);
                    assertEquals(expectedHtml, actualHtml,
                            "HTML diff output does not match expected for " + testName);
                }));
            }
        }

        return tests.stream();
    }

    /**
     * Scan the input resource directory and group filenames by the prefix
     * before the first '-'.
     */
    private Map<String, List<String>> discoverGroups() {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        try {
            // List files from the classpath resource directory
            Path inputPath = Paths.get("src/test/resources/input");
            if (!Files.isDirectory(inputPath)) {
                return groups;
            }
            try (var stream = Files.list(inputPath)) {
                stream.filter(p -> p.toString().endsWith(".xml"))
                        .map(p -> p.getFileName().toString())
                        .forEach(name -> {
                            String prefix = name.contains("-")
                                    ? name.substring(0, name.indexOf('-'))
                                    : stripExtension(name);
                            groups.computeIfAbsent(prefix, k -> new ArrayList<>()).add(name);
                        });
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return groups;
    }

    private String readResource(String path) {
        try (InputStream is = getClass().getResourceAsStream(path)) {
            if (is == null) {
                throw new IllegalArgumentException("Resource not found: " + path);
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String stripExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }
}
