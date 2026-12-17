package dev.sinnernpc;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.World;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class CitizensImportTest {
    private static final UUID FIRST = UUID.fromString("12345678-1234-1234-1234-123456789abc");
    private final World world = mock(World.class);

    private CitizensImport.Plan plan(String yaml, Map<UUID, NpcDefinition> existing)
            throws InvalidConfigurationException {
        return CitizensImport.plan(yaml.getBytes(StandardCharsets.UTF_8), existing,
                name -> name.equals("world") ? world : null);
    }

    @Test
    void importsSafeFieldsAndReportsUnsupportedBehaviorWithoutExecutingCommands() throws Exception {
        String yaml = """
                npc:
                  '1':
                    name: Guide
                    uuid: 12345678-1234-1234-1234-123456789abc
                    metadata:
                      nameplate-visible: false
                      glowing: true
                      silent-sounds: true
                      collidable: false
                    traits:
                      type: PLAYER
                      spawned: true
                      location: {world: world, x: '1.5', y: '70', z: '-2', yaw: '90', pitch: '0'}
                      skintrait: {textureRaw: dGV4dHVyZQ==, signature: c2ln, updateSkins: false}
                      lookclose: {enabled: true, range: 5, randomLook: true}
                      command: {command: 'op player'}
                      equipment:
                        hand: {type_key: minecraft:diamond_sword, enchantments: {sharpness: 5}}
                """;
        CitizensImport.Plan result = plan(yaml, Map.of());
        assertEquals(1, result.entries().size());
        NpcDefinition npc = result.entries().getFirst();
        assertEquals(FIRST, npc.id());
        assertEquals(EntityType.PLAYER, npc.type());
        assertEquals(1.5, npc.location().getX());
        assertEquals(90, npc.location().getYaw());
        assertEquals(new NpcDefinition.SignedSkin("dGV4dHVyZQ==", "c2ln"), npc.signedSkin());
        assertEquals(NpcDefinition.LookMode.NEAR, npc.lookMode());
        assertFalse(npc.nameVisible());
        assertEquals(Map.of(NpcDefinition.Flag.GLOWING, true, NpcDefinition.Flag.SILENT, true,
                NpcDefinition.Flag.COLLIDABLE, false), npc.flags());
        assertEquals("", npc.clickCommand());
        assertTrue(npc.equipment().isEmpty());
        assertTrue(String.join("\n", result.report()).contains("Traits not applied: command"));
        assertTrue(String.join("\n", result.report()).contains("metadata"));
        assertTrue(String.join("\n", result.report()).contains("Equipment slot hand"));
        assertTrue(String.join("\n", result.report()).contains("approximate"));
    }

    @Test
    void avoidsDuplicatesSkipsInvalidRecordsAndUsesStableIdsWhenMissing() throws Exception {
        String yaml = """
                npc:
                  '1':
                    name: Guide
                    uuid: 12345678-1234-1234-1234-123456789abc
                    traits:
                      type: PLAYER
                      spawned: true
                      location: {world: world, x: 1, y: 70, z: 2}
                  '2':
                    name: Guide
                    traits:
                      type: VILLAGER
                      spawned: true
                      location: {world: world, x: 2, y: 70, z: 3}
                      lookclose: {enabled: true, range: 9}
                      age: {age: -24000, locked: true}
                  '3':
                    name: Missing World
                    traits:
                      type: PLAYER
                      spawned: true
                      location: {world: missing, x: 0, y: 70, z: 0}
                  '4':
                    name: Despawned
                    traits:
                      type: PLAYER
                      spawned: false
                      location: {world: world, x: 0, y: 70, z: 0}
                  '5':
                    name: Invalid
                    traits: {spawned: true}
                """;
        CitizensImport.Plan first = plan(yaml, Map.of());
        assertEquals(3, first.entries().size());
        assertEquals(2, first.skipped());
        NpcDefinition second = first.entries().get(1);
        assertEquals(EntityType.VILLAGER, second.type());
        assertEquals("Guide (citizens-2)", second.name());
        assertEquals("Guide", second.displayName());
        assertEquals(NpcDefinition.LookMode.OFF, second.lookMode());
        assertEquals(new NpcDefinition.AgeSettings(-24000, true), second.ageSettings());
        assertFalse(first.entries().get(2).spawned());
        assertTrue(String.join("\n", first.report()).contains("Custom look range was not applied"));
        CitizensImport.Plan repeated = plan(yaml, Map.of(FIRST, first.entries().getFirst(),
                second.id(), second, first.entries().get(2).id(), first.entries().get(2)));
        assertTrue(repeated.entries().isEmpty());
        assertEquals(5, repeated.skipped());
    }

    @Test
    void rejectsMalformedInputAndDoesNotConvertBadStaticSkinToDifferentDynamicSkin() throws Exception {
        assertThrows(InvalidConfigurationException.class, () -> plan("npc: [", Map.of()));
        assertThrows(InvalidConfigurationException.class,
                () -> CitizensImport.plan(new byte[] {(byte) 0xff}, Map.of(), name -> world));
        String yaml = """
                npc:
                  '1':
                    name: Example
                    traits:
                      type: PLAYER
                      spawned: true
                      location: {world: world, x: 0, y: 70, z: 0}
                      skintrait: {textureRaw: invalid!, signature: c2ln, skinName: Notch, updateSkins: false}
                """;
        CitizensImport.Plan result = plan(yaml, Map.of());
        assertNull(result.entries().getFirst().signedSkin());
        assertEquals("", result.entries().getFirst().skinName());
        assertTrue(String.join("\n", result.report()).contains("Skin data could not be applied"));
    }

    @Test
    void reportsUnsupportedNameplateModesInsteadOfTreatingThemAsBooleans() throws Exception {
        String yaml = """
                npc:
                  '1':
                    name: Example
                    metadata: {nameplate-visible: hover, protected: false}
                    traits:
                      type: PLAYER
                      spawned: true
                      location: {world: world, x: 0, y: 70, z: 0}
                """;
        CitizensImport.Plan result = plan(yaml, Map.of());
        assertTrue(result.entries().getFirst().nameVisible());
        assertTrue(String.join("\n", result.report()).contains("Metadata not applied: nameplate-visible, protected"));
    }

    @Test
    void importsSheepFieldsAndReportsInvalidOrUnsupportedData() throws Exception {
        String yaml = """
                npc:
                  '1':
                    name: Sheep
                    metadata: {glowing: true}
                    traits:
                      type: SHEEP
                      spawned: true
                      location: {world: world, x: 0, y: 70, z: 0}
                      sheeptrait: {color: RED, sheared: false, extra: retained}
                  '2':
                    name: Invalid Sheep
                    traits:
                      type: SHEEP
                      spawned: true
                      location: {world: world, x: 0, y: 70, z: 0}
                      sheeptrait: {color: missing, sheared: 'true'}
                  '3':
                    name: Not Sheep
                    traits:
                      type: COW
                      spawned: true
                      location: {world: world, x: 0, y: 70, z: 0}
                      sheeptrait: {color: RED, sheared: true}
                """;
        CitizensImport.Plan result = plan(yaml, Map.of());
        NpcDefinition sheep = result.entries().getFirst();
        assertEquals(Map.of(NpcDefinition.Flag.GLOWING, true, NpcDefinition.Flag.SHEARED, false), sheep.flags());
        assertEquals(Map.of(NpcMobProperty.SHEEP_COLOR, "red"), sheep.properties());
        assertTrue(result.entries().get(1).flags().isEmpty());
        assertTrue(result.entries().get(1).properties().isEmpty());
        assertTrue(result.entries().get(2).properties().isEmpty());
        String report = String.join("\n", result.report());
        assertTrue(report.contains("Sheep trait fields not applied: extra"));
        assertTrue(report.contains("Sheep sheared state was not applied"));
        assertTrue(report.contains("Sheep color was not applied"));
        assertTrue(report.contains("Sheep trait not applied"));
    }

    @Test
    void importsBatAndArmorStandFlagsWithoutDiscardingUnrecognizedFields() throws Exception {
        String yaml = """
                npc:
                  '1':
                    name: Bat
                    traits:
                      type: BAT
                      spawned: true
                      location: {world: world, x: 0, y: 70, z: 0}
                      battrait: {awake: false}
                  '2':
                    name: Stand
                    traits:
                      type: ARMOR_STAND
                      spawned: true
                      location: {world: world, x: 0, y: 70, z: 0}
                      armorstandtrait:
                        gravity: false
                        hasarms: true
                        hasbaseplate: false
                        marker: true
                        small: true
                        visible: false
                        head: {x: 1.5707963267948966, y: 0, z: 0}
                        leftArm: {x: 1, y: 2}
                        extra: retained
                  '3':
                    name: Bad Bat
                    traits:
                      type: BAT
                      spawned: true
                      location: {world: world, x: 0, y: 70, z: 0}
                      battrait: {awake: 'false'}
                  '4':
                    name: Not Bat
                    traits:
                      type: COW
                      spawned: true
                      location: {world: world, x: 0, y: 70, z: 0}
                      battrait: {awake: true}
                """;
        CitizensImport.Plan result = plan(yaml, Map.of());
        assertEquals(false, result.entries().get(0).flags().get(NpcDefinition.Flag.BAT_AWAKE));
        assertEquals(Map.of(NpcDefinition.Flag.GRAVITY, false, NpcDefinition.Flag.ARMOR_STAND_ARMS, true,
                NpcDefinition.Flag.ARMOR_STAND_BASEPLATE, false, NpcDefinition.Flag.ARMOR_STAND_MARKER, true,
                NpcDefinition.Flag.ARMOR_STAND_SMALL, true, NpcDefinition.Flag.ARMOR_STAND_VISIBLE, false),
                result.entries().get(1).flags());
        assertEquals("90.0,0.0,0.0",
                result.entries().get(1).properties().get(NpcMobProperty.ARMOR_STAND_HEAD_POSE));
        assertFalse(result.entries().get(1).properties().containsKey(NpcMobProperty.ARMOR_STAND_LEFT_ARM_POSE));
        assertTrue(result.entries().get(2).flags().isEmpty());
        String report = String.join("\n", result.report());
        assertTrue(report.contains("armorstandtrait fields not applied: extra"));
        assertTrue(report.contains("armorstandtrait.leftArm pose not applied"));
        assertTrue(report.contains("battrait.awake not applied: invalid value"));
        assertTrue(report.contains("battrait not applied: invalid data or incompatible NPC type"));
    }

    @Test
    void importsOnlySimpleLinearRoutesInNumericOrder() throws Exception {
        String yaml = """
                npc:
                  '1':
                    name: Patrol
                    traits:
                      type: VILLAGER
                      spawned: true
                      location: {world: world, x: 0, y: 70, z: 0}
                      waypoints:
                        provider: linear
                        linear:
                          points:
                            '10':
                              location: {world: world, x: 10, y: 70, z: 0}
                              delay: 0
                            '2':
                              location: {world: world, x: 2, y: 70, z: 0}
                """;
        CitizensImport.Plan result = plan(yaml, Map.of());
        assertEquals(2, result.entries().getFirst().waypoints().size());
        assertEquals(2, result.entries().getFirst().waypoints().getFirst().location().getX());
        assertEquals(10, result.entries().getFirst().waypoints().getLast().location().getX());
        assertTrue(String.join("\n", result.report()).contains("imported approximately"));
        CitizensImport.Plan unsafe = plan(yaml.replace("delay: 0", "delay: 5"), Map.of());
        assertTrue(unsafe.entries().getFirst().waypoints().isEmpty());
        assertTrue(String.join("\n", unsafe.report()).contains("Waypoint route not applied"));
        CitizensImport.Plan trigger = plan(yaml.replace("delay: 0", "triggers: {0: {type: command}}"), Map.of());
        assertTrue(trigger.entries().getFirst().waypoints().isEmpty());
        CitizensImport.Plan delayed = plan(yaml.replace("delay: 0",
                "triggers: {0: {type: delay, delay: 20}, 1: {type: delay, delay: 10}}"), Map.of());
        assertEquals(30, delayed.entries().getFirst().waypoints().getLast().delayTicks());
        CitizensImport.Plan reverse = plan(yaml.replace("linear:\n", "linear:\n          cycle: true\n"), Map.of());
        assertTrue(reverse.entries().getFirst().reverseRoute());
    }

    @Test
    void importsGuidedPointsAndApproximateLinksWithoutStartingALinearPatrol() throws Exception {
        String yaml = """
                npc:
                  '1':
                    name: Guide
                    traits:
                      type: VILLAGER
                      spawned: true
                      location: {world: world, x: 0, y: 70, z: 0}
                      waypoints:
                        provider: guided
                        guided:
                          distance: 4
                          destinations:
                            '10':
                              location: {world: world, x: 8, y: 70, z: 0}
                            '2':
                              location: {world: world, x: 0, y: 70, z: 0}
                              triggers: {0: {type: delay, delay: 20}}
                          guides:
                            '0':
                              location: {world: world, x: 4, y: 70, z: 0}
                              triggers: {0: {type: delay, delay: 10}}
                """;
        CitizensImport.Plan result = plan(yaml, Map.of());
        NpcDefinition npc = result.entries().getFirst();
        assertEquals(true, npc.flags().get(NpcDefinition.Flag.GUIDE_ONLY));
        assertEquals(3, npc.waypoints().size());
        assertEquals(20, npc.waypoints().get(0).delayTicks());
        assertEquals(0, npc.waypoints().get(2).delayTicks());
        assertEquals(List.of(2), npc.waypoints().get(0).links());
        assertEquals(List.of(2), npc.waypoints().get(1).links());
        assertEquals(List.of(0, 1), npc.waypoints().get(2).links());
        String report = String.join("\n", result.report());
        assertTrue(report.contains("Guided helper waypoint delay was omitted"));
        assertTrue(report.contains("Destination delays may also run at intermediate points"));
        assertTrue(report.contains("destinations are points 1-2"));
        assertTrue(report.contains("random destination selection is not migrated"));

        CitizensImport.Plan legacy = plan(yaml.replace("destinations:", "availablewaypoints:")
                .replace("guides:", "helperwaypoints:"), Map.of());
        assertEquals(npc.waypoints(), legacy.entries().getFirst().waypoints());
        CitizensImport.Plan noDistance = plan(yaml.replace("          distance: 4\n", ""), Map.of());
        assertTrue(noDistance.entries().getFirst().waypoints().stream().allMatch(point -> point.links().isEmpty()));
        assertTrue(String.join("\n", noDistance.report()).contains("Link points manually"));
        CitizensImport.Plan duplicate = plan(yaml.replace("x: 4, y: 70", "x: 0, y: 70"), Map.of());
        assertTrue(duplicate.entries().getFirst().waypoints().isEmpty());
        assertTrue(String.join("\n", duplicate.report()).contains("same block"));
        CitizensImport.Plan unsupported = plan(yaml.replace("type: delay, delay: 20", "type: command, command: op"),
                Map.of());
        assertTrue(unsupported.entries().getFirst().waypoints().isEmpty());
        assertTrue(String.join("\n", unsupported.report()).contains("unsupported waypoint trigger"));
        CitizensImport.Plan invalidDistance = plan(yaml.replace("distance: 4", "distance: 0"), Map.of());
        assertTrue(invalidDistance.entries().getFirst().waypoints().isEmpty());
        assertTrue(String.join("\n", invalidDistance.report()).contains("invalid guided distance"));
    }
}
