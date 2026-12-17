package dev.sinnernpc;

import io.papermc.paper.entity.CollarColorable;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.bukkit.DyeColor;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Axolotl;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Cat;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Cow;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fox;
import org.bukkit.entity.Frog;
import org.bukkit.entity.Horse;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Llama;
import org.bukkit.entity.MushroomCow;
import org.bukkit.entity.Panda;
import org.bukkit.entity.Parrot;
import org.bukkit.entity.Pig;
import org.bukkit.entity.PigZombie;
import org.bukkit.entity.PufferFish;
import org.bukkit.entity.Rabbit;
import org.bukkit.entity.Salmon;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.Sniffer;
import org.bukkit.entity.Slime;
import org.bukkit.entity.TropicalFish;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.ZombieNautilus;
import org.bukkit.util.EulerAngle;

public enum NpcMobProperty {
    SHEEP_COLOR(Sheep.class, DyeColor.values()),
    COLLAR_COLOR(CollarColorable.class, DyeColor.values()),
    HORSE_COLOR(Horse.class, Horse.Color.values()),
    HORSE_STYLE(Horse.class, Horse.Style.values()),
    RABBIT_TYPE(Rabbit.class, Rabbit.Type.values()),
    FOX_TYPE(Fox.class, Fox.Type.values()),
    PARROT_VARIANT(Parrot.class, Parrot.Variant.values()),
    PANDA_MAIN_GENE(Panda.class, Panda.Gene.values()),
    PANDA_HIDDEN_GENE(Panda.class, Panda.Gene.values()),
    AXOLOTL_VARIANT(Axolotl.class, Axolotl.Variant.values()),
    LLAMA_COLOR(Llama.class, Llama.Color.values()),
    FISH_BODY_COLOR(TropicalFish.class, DyeColor.values()),
    FISH_PATTERN_COLOR(TropicalFish.class, DyeColor.values()),
    FISH_PATTERN(TropicalFish.class, TropicalFish.Pattern.values()),
    MUSHROOM_COW_VARIANT(MushroomCow.class, MushroomCow.Variant.values()),
    SALMON_VARIANT(Salmon.class, Salmon.Variant.values()),
    SNIFFER_STATE(Sniffer.class, Sniffer.State.values()),
    SLIME_SIZE(Slime.class, null),
    PUFFERFISH_PUFF(PufferFish.class, null),
    LLAMA_STRENGTH(Llama.class, null),
    VILLAGER_LEVEL(Villager.class, null),
    VILLAGER_EXPERIENCE(Villager.class, null),
    ANGER_TICKS(LivingEntity.class, null),
    ARMOR_STAND_BODY_POSE(ArmorStand.class, null),
    ARMOR_STAND_HEAD_POSE(ArmorStand.class, null),
    ARMOR_STAND_LEFT_ARM_POSE(ArmorStand.class, null),
    ARMOR_STAND_RIGHT_ARM_POSE(ArmorStand.class, null),
    ARMOR_STAND_LEFT_LEG_POSE(ArmorStand.class, null),
    ARMOR_STAND_RIGHT_LEG_POSE(ArmorStand.class, null),
    VILLAGER_PROFESSION(Villager.class, null),
    VILLAGER_TYPE(Villager.class, null),
    CAT_VARIANT(Cat.class, null),
    WOLF_VARIANT(Wolf.class, null),
    FROG_VARIANT(Frog.class, null),
    PIG_VARIANT(Pig.class, null),
    COW_VARIANT(Cow.class, null),
    CHICKEN_VARIANT(Chicken.class, null),
    ZOMBIE_NAUTILUS_VARIANT(ZombieNautilus.class, null),
    CAT_SOUND_VARIANT(Cat.class, null),
    WOLF_SOUND_VARIANT(Wolf.class, null),
    PIG_SOUND_VARIANT(Pig.class, null),
    COW_SOUND_VARIANT(Cow.class, null),
    CHICKEN_SOUND_VARIANT(Chicken.class, null);

    private final Class<?> entityClass;
    private final List<String> choices;

    NpcMobProperty(Class<?> entityClass, Enum<?>[] choices) {
        this.entityClass = entityClass;
        this.choices = choices == null ? List.of()
                : Arrays.stream(choices).map(value -> value.name().toLowerCase(Locale.ROOT)).toList();
    }

    public boolean supports(EntityType type) {
        if (this == ANGER_TICKS) {
            return type.getEntityClass() != null && (Bee.class.isAssignableFrom(type.getEntityClass())
                    || PigZombie.class.isAssignableFrom(type.getEntityClass()));
        }
        return type.getEntityClass() != null && entityClass.isAssignableFrom(type.getEntityClass());
    }

    public List<String> choices() {
        return switch (this) {
            case SLIME_SIZE -> List.of("1", "2", "4", "8");
            case PUFFERFISH_PUFF -> List.of("0", "1", "2");
            case LLAMA_STRENGTH, VILLAGER_LEVEL -> List.of("1", "2", "3", "4", "5");
            case VILLAGER_EXPERIENCE, ANGER_TICKS -> List.of("0", "100", "1200");
            case ARMOR_STAND_BODY_POSE, ARMOR_STAND_HEAD_POSE, ARMOR_STAND_LEFT_ARM_POSE,
                    ARMOR_STAND_RIGHT_ARM_POSE, ARMOR_STAND_LEFT_LEG_POSE, ARMOR_STAND_RIGHT_LEG_POSE ->
                    List.of("0,0,0");
            case VILLAGER_PROFESSION -> registryChoices(RegistryKey.VILLAGER_PROFESSION);
            case VILLAGER_TYPE -> registryChoices(RegistryKey.VILLAGER_TYPE);
            case CAT_VARIANT -> registryChoices(RegistryKey.CAT_VARIANT);
            case WOLF_VARIANT -> registryChoices(RegistryKey.WOLF_VARIANT);
            case FROG_VARIANT -> registryChoices(RegistryKey.FROG_VARIANT);
            case PIG_VARIANT -> registryChoices(RegistryKey.PIG_VARIANT);
            case COW_VARIANT -> registryChoices(RegistryKey.COW_VARIANT);
            case CHICKEN_VARIANT -> registryChoices(RegistryKey.CHICKEN_VARIANT);
            case ZOMBIE_NAUTILUS_VARIANT -> registryChoices(RegistryKey.ZOMBIE_NAUTILUS_VARIANT);
            case CAT_SOUND_VARIANT -> registryChoices(RegistryKey.CAT_SOUND_VARIANT);
            case WOLF_SOUND_VARIANT -> registryChoices(RegistryKey.WOLF_SOUND_VARIANT);
            case PIG_SOUND_VARIANT -> registryChoices(RegistryKey.PIG_SOUND_VARIANT);
            case COW_SOUND_VARIANT -> registryChoices(RegistryKey.COW_SOUND_VARIANT);
            case CHICKEN_SOUND_VARIANT -> registryChoices(RegistryKey.CHICKEN_SOUND_VARIANT);
            default -> choices;
        };
    }

    public boolean valid(String value) {
        if (this == SLIME_SIZE) {
            try {
                int size = Integer.parseInt(value);
                return size >= 1 && size <= 64;
            } catch (NumberFormatException exception) {
                return false;
            }
        }
        if (this == PUFFERFISH_PUFF) {
            return List.of("0", "1", "2").contains(value);
        }
        if (this == LLAMA_STRENGTH || this == VILLAGER_LEVEL
                || this == VILLAGER_EXPERIENCE || this == ANGER_TICKS) {
            try {
                int number = Integer.parseInt(value);
                return this == LLAMA_STRENGTH || this == VILLAGER_LEVEL
                        ? number >= 1 && number <= 5 : number >= 0;
            } catch (NumberFormatException exception) {
                return false;
            }
        }
        if (isArmorStandPose()) {
            return parsePose(value) != null;
        }
        return switch (this) {
            case VILLAGER_PROFESSION -> registryValue(RegistryKey.VILLAGER_PROFESSION, value) != null;
            case VILLAGER_TYPE -> registryValue(RegistryKey.VILLAGER_TYPE, value) != null;
            case CAT_VARIANT -> registryValue(RegistryKey.CAT_VARIANT, value) != null;
            case WOLF_VARIANT -> registryValue(RegistryKey.WOLF_VARIANT, value) != null;
            case FROG_VARIANT -> registryValue(RegistryKey.FROG_VARIANT, value) != null;
            case PIG_VARIANT -> registryValue(RegistryKey.PIG_VARIANT, value) != null;
            case COW_VARIANT -> registryValue(RegistryKey.COW_VARIANT, value) != null;
            case CHICKEN_VARIANT -> registryValue(RegistryKey.CHICKEN_VARIANT, value) != null;
            case ZOMBIE_NAUTILUS_VARIANT -> registryValue(RegistryKey.ZOMBIE_NAUTILUS_VARIANT, value) != null;
            case CAT_SOUND_VARIANT -> registryValue(RegistryKey.CAT_SOUND_VARIANT, value) != null;
            case WOLF_SOUND_VARIANT -> registryValue(RegistryKey.WOLF_SOUND_VARIANT, value) != null;
            case PIG_SOUND_VARIANT -> registryValue(RegistryKey.PIG_SOUND_VARIANT, value) != null;
            case COW_SOUND_VARIANT -> registryValue(RegistryKey.COW_SOUND_VARIANT, value) != null;
            case CHICKEN_SOUND_VARIANT -> registryValue(RegistryKey.CHICKEN_SOUND_VARIANT, value) != null;
            default -> choices.contains(value.toLowerCase(Locale.ROOT));
        };
    }

    private static <T extends Keyed> T registryValue(RegistryKey<T> registryKey, String value) {
        NamespacedKey key = NamespacedKey.fromString(value.toLowerCase(Locale.ROOT));
        return key == null ? null : RegistryAccess.registryAccess().getRegistry(registryKey).get(key);
    }

    private static <T extends Keyed> List<String> registryChoices(RegistryKey<T> registryKey) {
        return RegistryAccess.registryAccess().getRegistry(registryKey).keyStream()
                .map(NamespacedKey::toString).sorted().toList();
    }

    private boolean isArmorStandPose() {
        return switch (this) {
            case ARMOR_STAND_BODY_POSE, ARMOR_STAND_HEAD_POSE, ARMOR_STAND_LEFT_ARM_POSE,
                    ARMOR_STAND_RIGHT_ARM_POSE, ARMOR_STAND_LEFT_LEG_POSE, ARMOR_STAND_RIGHT_LEG_POSE -> true;
            default -> false;
        };
    }

    private static EulerAngle parsePose(String value) {
        String[] parts = value.split(",", -1);
        if (parts.length != 3) {
            return null;
        }
        double[] degrees = new double[3];
        try {
            for (int i = 0; i < parts.length; i++) {
                degrees[i] = Double.parseDouble(parts[i]);
                if (!Double.isFinite(degrees[i])) {
                    return null;
                }
                degrees[i] %= 360;
            }
        } catch (NumberFormatException exception) {
            return null;
        }
        return new EulerAngle(Math.toRadians(degrees[0]), Math.toRadians(degrees[1]), Math.toRadians(degrees[2]));
    }

    public void apply(LivingEntity entity, String value) {
        String normalized = value.toUpperCase(Locale.ROOT);
        switch (this) {
            case SHEEP_COLOR -> ((Sheep) entity).setColor(DyeColor.valueOf(normalized));
            case COLLAR_COLOR -> ((CollarColorable) entity).setCollarColor(DyeColor.valueOf(normalized));
            case HORSE_COLOR -> ((Horse) entity).setColor(Horse.Color.valueOf(normalized));
            case HORSE_STYLE -> ((Horse) entity).setStyle(Horse.Style.valueOf(normalized));
            case RABBIT_TYPE -> ((Rabbit) entity).setRabbitType(Rabbit.Type.valueOf(normalized));
            case FOX_TYPE -> ((Fox) entity).setFoxType(Fox.Type.valueOf(normalized));
            case PARROT_VARIANT -> ((Parrot) entity).setVariant(Parrot.Variant.valueOf(normalized));
            case PANDA_MAIN_GENE -> ((Panda) entity).setMainGene(Panda.Gene.valueOf(normalized));
            case PANDA_HIDDEN_GENE -> ((Panda) entity).setHiddenGene(Panda.Gene.valueOf(normalized));
            case AXOLOTL_VARIANT -> ((Axolotl) entity).setVariant(Axolotl.Variant.valueOf(normalized));
            case LLAMA_COLOR -> ((Llama) entity).setColor(Llama.Color.valueOf(normalized));
            case FISH_BODY_COLOR -> ((TropicalFish) entity).setBodyColor(DyeColor.valueOf(normalized));
            case FISH_PATTERN_COLOR -> ((TropicalFish) entity).setPatternColor(DyeColor.valueOf(normalized));
            case FISH_PATTERN -> ((TropicalFish) entity).setPattern(TropicalFish.Pattern.valueOf(normalized));
            case MUSHROOM_COW_VARIANT -> ((MushroomCow) entity).setVariant(MushroomCow.Variant.valueOf(normalized));
            case SALMON_VARIANT -> ((Salmon) entity).setVariant(Salmon.Variant.valueOf(normalized));
            case SNIFFER_STATE -> ((Sniffer) entity).setState(Sniffer.State.valueOf(normalized));
            case SLIME_SIZE -> ((Slime) entity).setSize(Integer.parseInt(value));
            case PUFFERFISH_PUFF -> ((PufferFish) entity).setPuffState(Integer.parseInt(value));
            case LLAMA_STRENGTH -> ((Llama) entity).setStrength(Integer.parseInt(value));
            case VILLAGER_LEVEL -> ((Villager) entity).setVillagerLevel(Integer.parseInt(value));
            case VILLAGER_EXPERIENCE -> ((Villager) entity).setVillagerExperience(Integer.parseInt(value));
            case ANGER_TICKS -> {
                if (entity instanceof Bee bee) {
                    bee.setAnger(Integer.parseInt(value));
                } else if (entity instanceof PigZombie pigZombie) {
                    pigZombie.setAnger(Integer.parseInt(value));
                } else {
                    throw new IllegalArgumentException("Entity does not support anger ticks");
                }
            }
            case ARMOR_STAND_BODY_POSE -> ((ArmorStand) entity).setBodyPose(
                    java.util.Objects.requireNonNull(parsePose(value)));
            case ARMOR_STAND_HEAD_POSE -> ((ArmorStand) entity).setHeadPose(
                    java.util.Objects.requireNonNull(parsePose(value)));
            case ARMOR_STAND_LEFT_ARM_POSE -> ((ArmorStand) entity).setLeftArmPose(
                    java.util.Objects.requireNonNull(parsePose(value)));
            case ARMOR_STAND_RIGHT_ARM_POSE -> ((ArmorStand) entity).setRightArmPose(
                    java.util.Objects.requireNonNull(parsePose(value)));
            case ARMOR_STAND_LEFT_LEG_POSE -> ((ArmorStand) entity).setLeftLegPose(
                    java.util.Objects.requireNonNull(parsePose(value)));
            case ARMOR_STAND_RIGHT_LEG_POSE -> ((ArmorStand) entity).setRightLegPose(
                    java.util.Objects.requireNonNull(parsePose(value)));
            case VILLAGER_PROFESSION -> ((Villager) entity).setProfession(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.VILLAGER_PROFESSION, value)));
            case VILLAGER_TYPE -> ((Villager) entity).setVillagerType(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.VILLAGER_TYPE, value)));
            case CAT_VARIANT -> ((Cat) entity).setCatType(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.CAT_VARIANT, value)));
            case WOLF_VARIANT -> ((Wolf) entity).setVariant(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.WOLF_VARIANT, value)));
            case FROG_VARIANT -> ((Frog) entity).setVariant(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.FROG_VARIANT, value)));
            case PIG_VARIANT -> ((Pig) entity).setVariant(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.PIG_VARIANT, value)));
            case COW_VARIANT -> ((Cow) entity).setVariant(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.COW_VARIANT, value)));
            case CHICKEN_VARIANT -> ((Chicken) entity).setVariant(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.CHICKEN_VARIANT, value)));
            case ZOMBIE_NAUTILUS_VARIANT -> ((ZombieNautilus) entity).setVariant(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.ZOMBIE_NAUTILUS_VARIANT, value)));
            case CAT_SOUND_VARIANT -> ((Cat) entity).setSoundVariant(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.CAT_SOUND_VARIANT, value)));
            case WOLF_SOUND_VARIANT -> ((Wolf) entity).setSoundVariant(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.WOLF_SOUND_VARIANT, value)));
            case PIG_SOUND_VARIANT -> ((Pig) entity).setSoundVariant(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.PIG_SOUND_VARIANT, value)));
            case COW_SOUND_VARIANT -> ((Cow) entity).setSoundVariant(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.COW_SOUND_VARIANT, value)));
            case CHICKEN_SOUND_VARIANT -> ((Chicken) entity).setSoundVariant(
                    java.util.Objects.requireNonNull(registryValue(RegistryKey.CHICKEN_SOUND_VARIANT, value)));
        }
    }
}
