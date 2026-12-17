package net.jaams.weaponry_ex.screen.data;

import java.util.List;

/** Ready palettes for the material and the handle, from the darkest colour to the lightest. */
public final class Palettes {

    public record Preset(String id, List<String> colors) {
    }

    public static final List<Preset> PRESETS = List.of(
            new Preset("gold", List.of("#5C3A0A", "#B8860B", "#F2C94C", "#FFF4B0")),
            new Preset("rose_gold", List.of("#5A2A2A", "#B76E6E", "#E8A9A0", "#FFE3DC")),
            new Preset("copper", List.of("#4A2014", "#9C4A2B", "#E07B53", "#FFC6A6")),
            new Preset("oxidized", List.of("#1E3B36", "#3E7F6F", "#5FB49C", "#B8F0DC")),
            new Preset("amethyst", List.of("#2A1240", "#6B3FA0", "#B48CE8", "#F0E2FF")),
            new Preset("emerald", List.of("#08331C", "#128C4B", "#3DDC84", "#C6FFDD")),
            new Preset("ruby", List.of("#3B0710", "#9B111E", "#E0115F", "#FFB3C6")),
            new Preset("sapphire", List.of("#0B1A4A", "#1F4FBF", "#5A8DEE", "#CFE0FF")),
            new Preset("ice", List.of("#1B4F72", "#5DADE2", "#AED6F1", "#FFFFFF")),
            new Preset("obsidian", List.of("#0B0714", "#2A1B3D", "#5B3F86", "#A58CD6")),
            new Preset("blaze", List.of("#4A0E00", "#C1440E", "#F39C12", "#FFF3B0")),
            new Preset("void", List.of("#000000", "#1A0F2E", "#4B2A80", "#C792FF")),
            new Preset("bone", List.of("#5E5646", "#A69C83", "#E3DCC6", "#FFFFF5")),
            new Preset("dark_wood", List.of("#2B1A0E", "#4E3220", "#7A5230", "#A8784A")),
            new Preset("birch", List.of("#6B5E45", "#BFAE85", "#E6DCC0", "#FFF8E6")),
            new Preset("leather", List.of("#3A1F12", "#6E3B22", "#A0613A", "#D19A6A")));

    private Palettes() {
    }
}
