package com.seqwawa.seq.ui;

import com.seqwawa.seq.utils.ComponentTextEditor;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;

public record HudLayout(Map<Character, Spot> spots) {
    static final int WHOLE = 10_000;
    private static final String PIECE = "[a-z]\\d{1,5}(?:-\\d{1,5}){1,8}x?";
    private static final Pattern CODE = Pattern.compile("\\[seqhud:(" + PIECE + "(?:;" + PIECE + "){0,11})]");

    record Spot(List<Integer> values, boolean hidden) {
        @Override
        public String toString() {
            return values.stream().map(String::valueOf).collect(Collectors.joining("-")) + (hidden ? "x" : "");
        }
    }

    record Found(int start, int end, HudLayout layout) {}

    static HudLayout now() {
        Map<Character, Spot> spots = new LinkedHashMap<>();
        for (HudPiece piece : HudPiece.all()) if (piece.shared()) spots.put(piece.code, piece.spot());
        return new HudLayout(spots);
    }

    public static HudLayout read(String text) {
        Found found = text == null ? null : find(text);
        return found == null ? null : found.layout();
    }

    static Found find(String text) {
        StringBuilder dense = new StringBuilder(text.length());
        int[] origin = new int[text.length()];
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c <= ' ' || c > '~') continue;
            origin[dense.length()] = i;
            dense.append(c);
        }
        var code = CODE.matcher(dense);
        while (code.find()) {
            HudLayout layout = parse(code.group(1));
            if (layout != null) return new Found(origin[code.start()], origin[code.end() - 1] + 1, layout);
        }
        return null;
    }

    private static HudLayout parse(String body) {
        Map<Character, Spot> spots = new LinkedHashMap<>();
        for (String part : body.split(";")) {
            boolean hidden = part.endsWith("x");
            List<Integer> values = new ArrayList<>();
            for (String value : part.substring(1, part.length() - (hidden ? 1 : 0)).split("-")) values.add(Integer.parseInt(value));
            spots.put(part.charAt(0), new Spot(List.copyOf(values), hidden));
        }
        return HudPiece.all().stream().anyMatch(piece -> spots.containsKey(piece.code)) ? new HudLayout(spots) : null;
    }

    public String code() {
        return spots.entrySet().stream().map(spot -> spot.getKey() + spot.getValue().toString())
                .collect(Collectors.joining(";", "[seqhud:", "]"));
    }

    void apply(List<HudPiece> pieces) {
        for (HudPiece piece : pieces) {
            Spot spot = spots.get(piece.code);
            if (spot != null) piece.move(spot);
        }
    }

    public static Component decorate(Component message) {
        Component shown = message;
        for (int links = 0; links < 8; links++) {
            var fragments = ComponentTextEditor.flatten(shown);
            Found found = find(ComponentTextEditor.textOf(fragments));
            if (found == null) return shown;
            shown = ComponentTextEditor.replaceRange(fragments, found.start(), found.end(), link(found.layout().code()));
        }
        return shown;
    }

    private static Component link(String code) {
        return Component.literal("[HUD layout]").withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
                .withUnderlined(true)
                .withInsertion(code)
                .withClickEvent(new ClickEvent.RunCommand("/seq hud " + code))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to try this HUD layout.\nYours stays unless you keep it."))));
    }
}
