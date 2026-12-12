package com.seqwawa.seq.update;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record ReleaseNotes(List<String> summary, List<Block> blocks) {
    public static final ReleaseNotes EMPTY = new ReleaseNotes(List.of(), List.of());

    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.*?)(?:\\s+#+)?\\s*$");
    private static final Pattern ITEM = Pattern.compile("^(\\s*)[-*+]\\s+(.*)$");
    private static final int MAX_DEPTH = 2;

    public ReleaseNotes {
        summary = List.copyOf(summary);
        blocks = List.copyOf(blocks);
    }

    public sealed interface Block {}

    public record Heading(String text) implements Block {}

    public record Item(int depth, List<Span> text) implements Block {
        public Item {
            text = List.copyOf(text);
        }
    }

    public record Paragraph(List<Span> text) implements Block {
        public Paragraph {
            text = List.copyOf(text);
        }
    }

    public record Span(String text, boolean bold) {}

    public boolean isEmpty() {
        return summary.isEmpty() && blocks.isEmpty();
    }

    public static ReleaseNotes parse(String markdown) {
        if (markdown == null || markdown.isBlank()) return EMPTY;
        String[] lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        int at = 0;
        while (at < lines.length && lines[at].isBlank()) at++;
        Matcher title = at < lines.length ? HEADING.matcher(lines[at]) : null;
        if (title != null && title.matches() && title.group(1).length() <= 2) at++;

        List<String> summary = new ArrayList<>();
        for (; at < lines.length; at++) {
            String line = lines[at];
            if (HEADING.matcher(line).matches() || ITEM.matcher(line).matches()) break;
            if (!line.isBlank()) summary.add(plain(inline(line.strip())));
        }

        List<Block> blocks = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        int depth = -1;
        boolean afterBlank = false;
        for (; at < lines.length; at++) {
            String line = lines[at];
            Matcher heading = HEADING.matcher(line);
            Matcher item = ITEM.matcher(line);
            if (line.isBlank()) {
                afterBlank = true;
                continue;
            }
            if (heading.matches()) {
                flush(blocks, text, depth);
                if (!heading.group(2).isBlank()) blocks.add(new Heading(plain(inline(heading.group(2)))));
                depth = -1;
            } else if (item.matches()) {
                flush(blocks, text, depth);
                depth = Math.min(MAX_DEPTH - 1, indent(item.group(1)) / 2);
                text.append(item.group(2).strip());
            } else if (!text.isEmpty() && (depth >= 0 ? !afterBlank || Character.isWhitespace(line.charAt(0)) : !afterBlank)) {
                text.append(' ').append(line.strip());
            } else {
                flush(blocks, text, depth);
                depth = -1;
                text.append(line.strip());
            }
            afterBlank = false;
        }
        flush(blocks, text, depth);
        return new ReleaseNotes(summary, blocks);
    }

    private static void flush(List<Block> blocks, StringBuilder text, int depth) {
        if (text.isEmpty()) return;
        List<Span> spans = inline(text.toString());
        blocks.add(depth >= 0 ? new Item(depth, spans) : new Paragraph(spans));
        text.setLength(0);
    }

    private static int indent(String whitespace) {
        int columns = 0;
        for (char c : whitespace.toCharArray()) columns += c == '\t' ? 4 : 1;
        return columns;
    }

    static List<Span> inline(String text) {
        List<Span> spans = new ArrayList<>();
        StringBuilder run = new StringBuilder();
        boolean bold = false;
        int boldStart = -1;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length() && "\\`*_[]()#+-.!".indexOf(text.charAt(i + 1)) >= 0) {
                run.append(text.charAt(i + 1));
                i += 2;
            } else if ((c == '*' || c == '_') && text.startsWith(String.valueOf(c).repeat(2), i)) {
                String marker = String.valueOf(c).repeat(2);
                if (bold) {
                    add(spans, run, true);
                    bold = false;
                    i += 2;
                } else if (text.indexOf(marker, i + 2) > i + 2) {
                    add(spans, run, false);
                    bold = true;
                    boldStart = i;
                    i += 2;
                } else {
                    run.append(marker);
                    i += 2;
                }
            } else if (c == '`') {
                int end = text.indexOf('`', i + 1);
                if (end > i) {
                    run.append(text, i + 1, end);
                    i = end + 1;
                } else {
                    run.append(c);
                    i++;
                }
            } else if (c == '[') {
                int close = text.indexOf(']', i + 1);
                boolean link = close > i && close + 1 < text.length() && text.charAt(close + 1) == '(';
                int end = link ? text.indexOf(')', close + 2) : -1;
                if (end > close) {
                    run.append(text, i + 1, close);
                    i = end + 1;
                } else {
                    run.append(c);
                    i++;
                }
            } else {
                run.append(c);
                i++;
            }
        }
        if (bold) {
            run.insert(0, text, boldStart, boldStart + 2);
        }
        add(spans, run, false);
        return merge(spans);
    }

    private static void add(List<Span> spans, StringBuilder run, boolean bold) {
        if (!run.isEmpty()) spans.add(new Span(run.toString(), bold));
        run.setLength(0);
    }

    private static List<Span> merge(List<Span> spans) {
        List<Span> merged = new ArrayList<>();
        for (Span span : spans) {
            if (!merged.isEmpty() && merged.getLast().bold() == span.bold()) {
                merged.set(merged.size() - 1, new Span(merged.getLast().text() + span.text(), span.bold()));
            } else {
                merged.add(span);
            }
        }
        return merged;
    }

    public static String plain(List<Span> spans) {
        StringBuilder text = new StringBuilder();
        for (Span span : spans) text.append(span.text());
        return text.toString();
    }
}
