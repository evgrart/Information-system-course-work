package ru.itmo.is.tools;

import org.apache.fop.apps.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.regex.Pattern;

/** Builds the individual reports and supplies the presentation's PDF formatting. */
final class Reports {
    static void build(Path root) throws Exception {
        for (String stage : List.of("part1", "part2", "part3", "part4")) {
            Path folder = root.resolve("docs").resolve(stage);
            Path output = folder.resolve(".latex-build");
            Files.createDirectories(output);
            var command = List.of("xelatex", "-interaction=nonstopmode", "-halt-on-error",
                    "-file-line-error", "-no-shell-escape", "-output-directory=.latex-build", "report.tex");
            for (int pass = 1; pass <= 3; pass++) {
                var result = Processes.capture(command, folder, Map.of(), null, Duration.ofMinutes(2));
                Files.writeString(output.resolve("pass-" + pass + ".txt"), result.out() + result.error());
                if (result.code() != 0) {
                    throw new IllegalStateException("XeLaTeX failed. See " + output.resolve("pass-" + pass + ".txt"));
                }
            }
            Path log = output.resolve("report.log");
            String messages = Files.readString(log);
            if (messages.contains("Overfull") || messages.contains("Missing character:")
                    || messages.contains("There were undefined references")
                    || messages.contains("Rerun to get cross-references right")) {
                throw new IllegalStateException("Check the PDF layout and references in " + log);
            }
            Files.copy(output.resolve("report.pdf"), folder.resolve("report.pdf"), StandardCopyOption.REPLACE_EXISTING);
            System.out.println("PDF " + folder.resolve("report.pdf"));
        }
    }

    static List<String> students(com.fasterxml.jackson.databind.JsonNode data) {
        var names = new ArrayList<String>();
        for (var name : data.path("students")) {
            if (!name.isTextual() || name.asText().isBlank()) throw new IllegalArgumentException("Invalid student name");
            names.add(name.asText());
        }
        if (names.isEmpty()) throw new IllegalArgumentException("Missing report students");
        return List.copyOf(names);
    }
    static FopFactory factory(Path root) throws Exception {
        Path fonts = Path.of(System.getenv().getOrDefault("COURSE_FONTS", "C:/Windows/Fonts"));
        var config = new StringBuilder("<fop version=\"1.0\"><strict-validation>true</strict-validation><renderers><renderer mime=\"application/pdf\"><fonts>");
        String[][] specs = {{"times.ttf", "Times New Roman", "normal", "normal"}, {"timesbd.ttf", "Times New Roman", "normal", "bold"}, {"timesi.ttf", "Times New Roman", "italic", "normal"}, {"timesbi.ttf", "Times New Roman", "italic", "bold"}, {"consola.ttf", "Consolas", "normal", "normal"}};
        for (var spec : specs) {
            Path file = fonts.resolve(spec[0]); if (!Files.isRegularFile(file)) throw new IllegalStateException("Missing font " + file + "; set COURSE_FONTS");
            config.append("<font embed-url=\"").append(file.toUri()).append("\"><font-triplet name=\"").append(spec[1]).append("\" style=\"").append(spec[2]).append("\" weight=\"").append(spec[3]).append("\"/></font>");
        }
        config.append("</fonts></renderer></renderers></fop>");
        return new FopConfParser(new ByteArrayInputStream(config.toString().getBytes(StandardCharsets.UTF_8)), root.toUri()).getFopFactoryBuilder().build();
    }
    static String inline(String text, boolean breaks) {
        var pattern = Pattern.compile("\\*\\*(.*?)\\*\\*|\\[([^]]+)\\]\\((https?://[^)]+)\\)|`([^`]+)`|<br\\s*/?>");
        var match = pattern.matcher(text); var result = new StringBuilder(); int end = 0;
        while (match.find()) {
            result.append(escaped(text.substring(end, match.start()), breaks));
            if (match.group(1) != null) result.append("<fo:inline font-weight=\"bold\">").append(escaped(match.group(1), breaks)).append("</fo:inline>");
            else if (match.group(2) != null) result.append("<fo:basic-link external-destination=\"url('").append(Models.xml(match.group(3))).append("')\">").append(escaped(match.group(2), breaks)).append("</fo:basic-link>");
            else if (match.group(4) != null) result.append(escaped(match.group(4), breaks));
            else result.append("<fo:inline linefeed-treatment=\"preserve\">&#10;</fo:inline>");
            end = match.end();
        }
        return result.append(escaped(text.substring(end), breaks)).toString();
    }
    private static String escaped(String text, boolean breaks) { return Models.xml(breaks ? text.replace("_", "_\u200b").replace("/", "/\u200b") : text); }
}
