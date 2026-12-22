package com.macroslop;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Granular block-target configuration for the Mining Macro:
 *  - Mithril & Titanium tab: individual toggle for every Mithril tier + Titanium priority
 *  - Ores & Blocks tab: master Classic Ores toggle + Normal Ores, Raw Ore Blocks, and Literal Mineral Blocks
 */
public class MiningBlocksScreen extends Screen {
    public enum Tab { MITHRIL, ORES, GEMSTONES, HOLLOWS }

    private final Screen parent;
    private final MacroslopConfig config;
    private Tab tab;

    private int shellX, shellY, shellW, shellH;
    private int left, panelWidth, bodyY;

    public MiningBlocksScreen(Screen parent, Tab initialTab) {
        super(Component.literal("Mining Targets"));
        this.parent = parent;
        this.config = MacroslopClient.getConfig();
        this.tab = initialTab != null ? initialTab : Tab.MITHRIL;
    }

    @Override
    protected void init() {
        config.normalize();
        com.macroslop.config.MiningConfig mcCfg = config.mining;

        panelWidth = config.uiSize.panelWidth(this.width);
        shellW = Math.max(480, panelWidth + 24);
        shellH = Math.max(276, Math.min(config.uiSize.panelHeight(this.height), this.height - 16));
        shellX = (this.width - shellW) / 2;
        shellY = (this.height - shellH) / 2;
        left = shellX + 12;

        // Back `<` and Close `×`
        this.addRenderableWidget(ModernUi.button(shellX + 10, shellY + 9, 20, 20, "<", ModernUi.Style.GHOST, this::onClose));
        this.addRenderableWidget(ModernUi.button(shellX + shellW - 28, shellY + 9, 20, 20, "×", ModernUi.Style.GHOST, this::onClose));

        // Underline tabs
        int tabY = shellY + 40;
        this.addRenderableWidget(ModernUi.underlineTab(
                left, tabY, 100, 18, "Mithril & Ti",
                tab == Tab.MITHRIL, ModernUi.secondary(),
                () -> { tab = Tab.MITHRIL; this.rebuildWidgets(); }));

        this.addRenderableWidget(ModernUi.underlineTab(
                left + 104, tabY, 104, 18, "Ores & Blocks",
                tab == Tab.ORES, ModernUi.AMBER,
                () -> { tab = Tab.ORES; this.rebuildWidgets(); }));

        this.addRenderableWidget(ModernUi.underlineTab(
                left + 212, tabY, 90, 18, "Gemstones",
                tab == Tab.GEMSTONES, ModernUi.PURPLE,
                () -> { tab = Tab.GEMSTONES; this.rebuildWidgets(); }));

        this.addRenderableWidget(ModernUi.underlineTab(
                left + 306, tabY, 120, 18, "Hollows / Glacite",
                tab == Tab.HOLLOWS, ModernUi.primary(),
                () -> { tab = Tab.HOLLOWS; this.rebuildWidgets(); }));

        bodyY = tabY + 26;
        int halfW = (panelWidth - 8) / 2;
        int halfW2 = panelWidth - halfW - 8;

        if (tab == Tab.MITHRIL) {
            int y = bodyY;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, halfW, 30,
                    "Titanium", "Polished Diorite",
                    mcCfg.mineTitanium,
                    t -> { mcCfg.mineTitanium = t.getState(); config.save(); }));

            this.addRenderableWidget(ModernUi.toggleCard(
                    left + halfW + 8, y, halfW2, 30,
                    "Titanium Priority", "Always mine Titanium first",
                    mcCfg.titaniumPriority,
                    t -> { mcCfg.titaniumPriority = t.getState(); config.save(); }));

            y += 36;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, halfW, 30,
                    "Dark Prismarine", "Medium Mithril (Dark)",
                    mcCfg.mineMithrilDarkPrismarine,
                    t -> { mcCfg.mineMithrilDarkPrismarine = t.getState(); config.save(); }));

            this.addRenderableWidget(ModernUi.toggleCard(
                    left + halfW + 8, y, halfW2, 30,
                    "Prismarine Bricks", "Medium Mithril (Bricks)",
                    mcCfg.mineMithrilPrismarineBricks,
                    t -> { mcCfg.mineMithrilPrismarineBricks = t.getState(); config.save(); }));

            y += 36;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, halfW, 30,
                    "Prismarine", "Medium Mithril (Standard)",
                    mcCfg.mineMithrilPrismarine,
                    t -> { mcCfg.mineMithrilPrismarine = t.getState(); config.save(); }));

            this.addRenderableWidget(ModernUi.toggleCard(
                    left + halfW + 8, y, halfW2, 30,
                    "Light Blue Wool", "High-Tier Blue Mithril",
                    mcCfg.mineMithrilLightBlueWool,
                    t -> { mcCfg.mineMithrilLightBlueWool = t.getState(); config.save(); }));

            y += 36;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, halfW, 30,
                    "Gray Wool", "Low-Tier Gray Mithril",
                    mcCfg.mineMithrilGrayWool,
                    t -> { mcCfg.mineMithrilGrayWool = t.getState(); config.save(); }));

            this.addRenderableWidget(ModernUi.toggleCard(
                    left + halfW + 8, y, halfW2, 30,
                    "Cyan Terracotta", "Low-Tier Clay Mithril",
                    mcCfg.mineMithrilCyanTerracotta,
                    t -> { mcCfg.mineMithrilCyanTerracotta = t.getState(); config.save(); }));
        } else if (tab == Tab.ORES) {
            int y = bodyY;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, panelWidth, 34,
                    "Enable Classic Ores & Blocks", "Master switch for all ore & mineral block targets below",
                    mcCfg.mineClassicOres,
                    t -> { mcCfg.mineClassicOres = t.getState(); config.save(); }));

            y += 42;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, panelWidth, 34,
                    "Normal Ores (Stone & Deepslate)", "Coal, Iron, Gold, Lapis, Redstone, Emerald, Diamond, Copper, Quartz",
                    mcCfg.mineNormalOres,
                    t -> { mcCfg.mineNormalOres = t.getState(); config.save(); }));

            y += 40;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, panelWidth, 34,
                    "Raw Ore Blocks (Modern MC)", "Raw Iron Block, Raw Gold Block, Raw Copper Block",
                    mcCfg.mineRawOreBlocks,
                    t -> { mcCfg.mineRawOreBlocks = t.getState(); config.save(); }));

            y += 40;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, panelWidth, 34,
                    "Literal Mineral Blocks (Pure Ores)", "Coal, Iron, Gold, Lapis, Redstone, Emerald, Diamond & Copper Blocks",
                    mcCfg.mineLiteralMineralBlocks,
                    t -> { mcCfg.mineLiteralMineralBlocks = t.getState(); config.save(); }));
        } else if (tab == Tab.GEMSTONES) {
            int y = bodyY;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, halfW, 28,
                    "Enable Gemstones", "Mine stained glass & panes",
                    mcCfg.mineGemstones,
                    t -> { mcCfg.mineGemstones = t.getState(); config.save(); }));

            this.addRenderableWidget(ModernUi.toggleCard(
                    left + halfW + 8, y, halfW2, 28,
                    "Include Panes", "Target thin stained glass panes",
                    mcCfg.mineGemstonePanes,
                    t -> { mcCfg.mineGemstonePanes = t.getState(); config.save(); }));

            y += 34;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, halfW, 28,
                    "Ruby", "Red Glass", mcCfg.gemRuby,
                    t -> { mcCfg.gemRuby = t.getState(); config.save(); }));
            this.addRenderableWidget(ModernUi.toggleCard(
                    left + halfW + 8, y, halfW2, 28,
                    "Amber", "Orange Glass", mcCfg.gemAmber,
                    t -> { mcCfg.gemAmber = t.getState(); config.save(); }));

            y += 32;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, halfW, 28,
                    "Topaz", "Yellow Glass", mcCfg.gemTopaz,
                    t -> { mcCfg.gemTopaz = t.getState(); config.save(); }));
            this.addRenderableWidget(ModernUi.toggleCard(
                    left + halfW + 8, y, halfW2, 28,
                    "Jade", "Lime Glass", mcCfg.gemJade,
                    t -> { mcCfg.gemJade = t.getState(); config.save(); }));

            y += 32;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, halfW, 28,
                    "Sapphire", "Light Blue Glass", mcCfg.gemSapphire,
                    t -> { mcCfg.gemSapphire = t.getState(); config.save(); }));
            this.addRenderableWidget(ModernUi.toggleCard(
                    left + halfW + 8, y, halfW2, 28,
                    "Amethyst", "Purple Glass", mcCfg.gemAmethyst,
                    t -> { mcCfg.gemAmethyst = t.getState(); config.save(); }));

            y += 32;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, halfW, 28,
                    "Jasper", "Magenta Glass", mcCfg.gemJasper,
                    t -> { mcCfg.gemJasper = t.getState(); config.save(); }));
            this.addRenderableWidget(ModernUi.toggleCard(
                    left + halfW + 8, y, halfW2, 28,
                    "Opal", "White Glass", mcCfg.gemOpal,
                    t -> { mcCfg.gemOpal = t.getState(); config.save(); }));
        } else {
            int y = bodyY;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, panelWidth, 34,
                    "Hardstone (Stone / Infested)", "Target Stone during Crystal Hollows mining",
                    mcCfg.mineHardstone,
                    t -> { mcCfg.mineHardstone = t.getState(); config.save(); }));

            y += 40;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, panelWidth, 34,
                    "Glacite (Packed Ice)", "Glacite Tunnels icy veins",
                    mcCfg.mineGlacite,
                    t -> { mcCfg.mineGlacite = t.getState(); config.save(); }));

            y += 40;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, panelWidth, 34,
                    "Umber (Terracotta / Red Sandstone)", "Glacite Tunnels brown/red clay formations",
                    mcCfg.mineUmber,
                    t -> { mcCfg.mineUmber = t.getState(); config.save(); }));

            y += 40;
            this.addRenderableWidget(ModernUi.toggleCard(
                    left, y, panelWidth, 34,
                    "Tungsten (Clay / Cobblestone)", "Glacite Tunnels gray metallic veins",
                    mcCfg.mineTungsten,
                    t -> { mcCfg.mineTungsten = t.getState(); config.save(); }));
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        String sub = switch (tab) {
            case MITHRIL -> "Individual Mithril & Titanium Tiers";
            case ORES -> "Ores, Raw Ore & Mineral Blocks";
            case GEMSTONES -> "Crystal Hollows Gemstones & Panes";
            case HOLLOWS -> "Hardstone, Glacite, Umber & Tungsten";
        };
        int accent = switch (tab) {
            case MITHRIL -> ModernUi.secondary();
            case ORES -> ModernUi.AMBER;
            case GEMSTONES -> ModernUi.PURPLE;
            case HOLLOWS -> ModernUi.primary();
        };
        ModernUi.drawSubShell(g, this.font, this.width, this.height,
                shellX, shellY, shellW, shellH,
                "Mining Targets", sub, tab.name(), accent);

        g.fill(left, shellY + 58, left + panelWidth, shellY + 59, ModernUi.border());
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        config.save();
        if (this.minecraft != null) this.minecraft.gui.setScreen(this.parent);
    }
}
