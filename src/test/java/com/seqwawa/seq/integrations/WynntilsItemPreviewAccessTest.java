package com.seqwawa.seq.integrations;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.seqwawa.seq.model.ChatItemPreview;
import com.wynntils.models.character.type.ClassType;
import com.wynntils.models.gear.type.ConsumableType;
import com.wynntils.models.gear.type.GearAttackSpeed;
import com.wynntils.models.gear.type.GearRequirements;
import com.wynntils.models.gear.type.GearType;
import com.wynntils.models.items.items.game.CraftedConsumableItem;
import com.wynntils.models.items.items.game.CraftedGearItem;
import com.wynntils.models.items.items.game.MountItem;
import com.wynntils.models.elements.type.Element;
import com.wynntils.models.elements.type.Skill;
import com.wynntils.models.mount.type.MountColorInfo;
import com.wynntils.models.mount.type.MountInfo;
import com.wynntils.models.mount.type.MountStat;
import com.wynntils.models.mount.type.MountType;
import com.wynntils.models.stats.type.DamageType;
import com.wynntils.models.elements.type.Powder;
import com.wynntils.models.gear.type.GearInstanceRequirements;
import com.wynntils.models.items.properties.CraftedItemProperty;
import com.wynntils.models.stats.builders.MiscStatKind;
import com.wynntils.models.stats.type.MiscStatType;
import com.wynntils.models.stats.type.StatActualValue;
import com.wynntils.models.stats.type.StatPossibleValues;
import com.wynntils.models.stats.type.StatType;
import com.wynntils.models.stats.type.StatUnit;
import com.wynntils.models.wynnitem.type.ConsumableEffect;
import com.wynntils.models.wynnitem.type.NamedItemEffect;
import com.wynntils.utils.type.CappedValue;
import com.wynntils.utils.type.Pair;
import com.wynntils.utils.type.RangedValue;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class WynntilsItemPreviewAccessTest {
    @BeforeAll
    static void bootstrapRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void omitsCraftedGearBaseStatsAndRequirementsSections() {
        CraftedGearItem gear = craftedSpear(List.of());

        List<ChatItemPreview.Section> sections = WynntilsItemPreviewAccess.sections(gear);

        assertEquals(List.of(), sections);
    }

    @Test
    void createsEveryMountV3Section() {
        MountInfo info = new MountInfo(
                84,
                new MountColorInfo(1, "midnight", "Midnight", List.of()),
                new MountColorInfo(2, "silver", "Silver", List.of()),
                new CappedValue(73, 100),
                Map.of(MountStat.SPEED, new CappedValue(12, 20), MountStat.JUMP_HEIGHT, new CappedValue(4, 8)),
                true,
                Map.of(MountStat.SPEED, 25, MountStat.JUMP_HEIGHT, 10));
        MountItem mount = new MountItem("Zephyr", MountType.WYVERN, info, true);

        List<ChatItemPreview.Section> sections = WynntilsItemPreviewAccess.sections(mount);

        assertEquals(List.of(
                        "Type: Wyvern",
                        "Form: Summon Item",
                        "Potential: 84",
                        "Primary Color: Midnight",
                        "Secondary Color: Silver",
                        "Energy: 73/100"),
                sections.get(0).lines());
        assertEquals(List.of("Speed: 12/20 • Max: ~25", "Jump Height: 4/8 • Max: ~10"),
                sections.get(1).lines());
    }

    @Test
    void createsCraftedConsumableUsesDurationAndEffectsSections() {
        CraftedConsumableItem consumable = new CraftedConsumableItem(
                "Restorative Tonic",
                ConsumableType.POTION,
                105,
                List.of(),
                List.of(
                        new NamedItemEffect(ConsumableEffect.HEAL, 4500),
                        new NamedItemEffect(ConsumableEffect.DURATION, 180)),
                List.of(),
                new CappedValue(2, 3),
                "",
                "Crafter");

        List<ChatItemPreview.Section> sections = WynntilsItemPreviewAccess.sections(consumable);

        assertEquals(List.of("Uses: 2/3"), sections.get(0).lines());
        assertEquals(List.of("Heal: +4500 Health", "Duration: 180s"), sections.get(1).lines());
    }

    @Test
    void readsCraftedRollsFromTheStatMeter() {
        CraftedGearItem gear = craftedSpear(List.of(
                new StatActualValue(WALK_SPEED, 12, RangedValue.NONE, false, new CappedValue(3, 4)),
                new StatActualValue(MANA_REGEN, -5, RangedValue.NONE, false, CappedValue.EMPTY)));

        assertEquals(List.of("+12% Walk Speed [75%]", "-5/5s Mana Regen"), WynntilsItemPreviewAccess.statLines(gear));
        assertEquals(List.of(new ChatItemPreview.StatRoll("walkSpeed", "WALK_SPEED", "Walk Speed", 12, 75f)),
                WynntilsItemPreviewAccess.statRolls(gear));
    }

    @Test
    void readsCraftedRollsFromPossibleValuesWhenWynntilsHasThem() {
        StatActualValue walkSpeed = new StatActualValue(WALK_SPEED, 15, RangedValue.NONE, false, new CappedValue(1, 4));
        LegacyCraftedItem item = new LegacyCraftedItem(
                List.of(walkSpeed), List.of(new StatPossibleValues(WALK_SPEED, RangedValue.of(10, 20), 15, false)));

        List<WynntilsItemPreviewAccess.Roll> rolls = WynntilsItemPreviewAccess.CraftedRolls.rolls(
                item, WynntilsItemPreviewAccess.CraftedRolls.possibleValuesGetter(LegacyCraftedItem.class));

        assertEquals(List.of(new WynntilsItemPreviewAccess.Roll(walkSpeed, 50f)), rolls);
    }

    @Test
    void namesPowdersWithOrWithoutTiers() {
        assertEquals("EARTH, FIRE", WynntilsItemPreviewAccess.powderNames(
                List.of(Pair.of(Powder.EARTH, 6), Pair.of(Powder.FIRE, 3))));
        assertEquals("EARTH, FIRE", WynntilsItemPreviewAccess.powderNames(List.of(Powder.EARTH, Powder.FIRE)));
    }

    private static final StatType WALK_SPEED = new MiscStatType(
            "WALK_SPEED", "Walk Speed", "walkSpeed", "SPD", StatUnit.PERCENT,
            StatType.SpecialStatType.NONE, MiscStatKind.WALK_SPEED);
    private static final StatType MANA_REGEN = new MiscStatType(
            "MANA_REGEN", "Mana Regen", "manaRegen", "MR", StatUnit.PER_5_S,
            StatType.SpecialStatType.NONE, MiscStatKind.MANA_REGEN);

    private static CraftedGearItem craftedSpear(List<StatActualValue> identifications) {
        return new CraftedGearItem(
                "Forged Spear",
                GearType.SPEAR,
                725,
                1250,
                new CappedValue(180, 220),
                GearAttackSpeed.FAST,
                List.of(Pair.of(DamageType.NEUTRAL, RangedValue.of(450, 600))),
                List.of(Pair.of(Element.FIRE, 80)),
                new GearRequirements(
                        105,
                        Optional.of(ClassType.WARRIOR),
                        List.of(Pair.of(Skill.STRENGTH, 70)),
                        Optional.of("A Journey Beyond")),
                new GearInstanceRequirements(true, true, Map.of(), true),
                identifications,
                3);
    }

    /** Wynntils 4.2.9's crafted item: possible values on the item, no roll meter on its stats. */
    public static final class LegacyCraftedItem implements CraftedItemProperty {
        private final List<StatActualValue> identifications;
        private final List<StatPossibleValues> possibleValues;

        LegacyCraftedItem(List<StatActualValue> identifications, List<StatPossibleValues> possibleValues) {
            this.identifications = identifications;
            this.possibleValues = possibleValues;
        }

        public List<StatPossibleValues> getPossibleValues() {
            return possibleValues;
        }

        @Override
        public List<StatActualValue> getIdentifications() {
            return identifications;
        }

        @Override
        public List<StatType> getStatTypes() {
            return identifications.stream().map(StatActualValue::statType).toList();
        }

        @Override
        public ClassType getRequiredClass() {
            return null;
        }

        @Override
        public String getCreator() {
            return "";
        }

        @Override
        public String getName() {
            return "Legacy Crafted";
        }
    }
}
