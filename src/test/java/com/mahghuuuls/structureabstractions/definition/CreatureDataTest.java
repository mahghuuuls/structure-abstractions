package com.mahghuuuls.structureabstractions.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import org.junit.jupiter.api.Test;

import net.minecraft.nbt.JsonToNBT;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;

import com.mahghuuuls.structureabstractions.api.CreatureEntry;
import com.mahghuuuls.structureabstractions.api.CreatureSet;
import com.mahghuuuls.structureabstractions.geometry.Box;

/** The text of a creature that is taken from a living one. */
class CreatureDataTest {

    private static final String LIFE = "Pos:[1.0d,2.0d,3.0d],Motion:[0.0d,0.0d,0.0d],Rotation:[90.0f,0.0f],UUIDMost:5L,UUIDLeast:6L,Dimension:0,Health:3.5f,AbsorptionAmount:1.0f,"
            + "Attributes:[{Base:20.0d,Name:\"generic.maxHealth\"}],HurtTime:5s,HurtByTimestamp:7,DeathTime:0s,HurtBy:\"x\",Anger:3s,InLove:600,LoveCauseMost:1L,LoveCauseLeast:2L,"
            + "Fire:20s,Air:300s,FallDistance:1.5f,OnGround:1b,FallFlying:0b,PortalCooldown:0,Leashed:1b,Leash:{X:1,Y:2,Z:3},ForgeData:{a:1},ForgeCaps:{\"b:c\":{}},"
            + "APX:1,APY:2,APZ:3,BoundX:1,BoundY:2,BoundZ:3,LifeTicks:90,ConversionTime:5,ConversionPlayerMost:1L,ConversionPlayerLeast:2L,SkeletonTrapTime:3,SpellTicks:4,Invul:5,ignited:1b,WillExplode:1b,Sitting:1b,Command:1,TamedDragon:1b,TamingPlayer:5,TamingLevel:3,CrystalBound:1b,"
            + "HasHomePosition:1b,HomeAreaX:1,HomeAreaY:2,HomeAreaZ:3,HomeDimension:0,HomePos:{X:1},ReturningHome:1b,WormHome:{X:1},OwnerUUID:\"a\",HiveUUIDMost:1L,HiveUUIDLeast:2L,CommanderUUID:\"b\",";
    private static final String KEPT = "CustomName:\"The \\\"Boss\\\"\",ArmorItems:[{},{},{id:\"minecraft:iron_chestplate\",Count:1b,Damage:0s},{}],ArmorDropChances:[0.085f,0.085f,1.0f,0.085f],Tags:[],"
            + "ActiveEffects:[{Id:1b,Duration:100}],Size:3,Fuse:10s,MadeHome:1b,Age:-500,Colors:[I;1,2]";

    private final List<String> problems = new ArrayList<>();

    private static NBTTagCompound parse(String text) {
        try {
            return JsonToNBT.getTagFromJson(text);
        } catch (net.minecraft.nbt.NBTException e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    @Test
    void whatBelongsToOneLifeIsLeftOutAndTheRestIsKept() {
        String text = CreatureData.textOf(parse("{" + LIFE + KEPT + "}"), problems);
        assertEquals(new ArrayList<>(), problems);
        assertEquals(parse("{" + KEPT + "}"), parse(text));
    }

    @Test
    void ridersAreCleanedLikeTheCreatureAndKeepTheirKind() {
        NBTTagCompound mount = parse("{" + LIFE + "Tame:1b,Passengers:[{id:\"minecraft:armor_stand\"}]}");
        NBTTagCompound rider = parse("{" + LIFE + "CustomName:\"Rider\"}");
        NBTTagCompound onTop = parse("{" + LIFE + "Size:1}");
        CreatureData.name(onTop, new ResourceLocation("zoo:slime"));
        CreatureData.seat(rider, Arrays.asList(onTop));
        CreatureData.name(rider, new ResourceLocation("zoo:rider"));
        CreatureData.seat(mount, Arrays.asList(rider));
        String text = CreatureData.textOf(mount, problems);
        assertEquals(new ArrayList<>(), problems);
        assertEquals(parse("{Tame:1b,Passengers:[{id:\"zoo:rider\",CustomName:\"Rider\",Passengers:[{id:\"zoo:slime\",Size:1}]}]}"), parse(text));
        CreatureBody body = CreatureData.body(new ResourceLocation("zoo:mount"), CreatureData.read(text, new HashSet<>(), problems));
        assertEquals("[zoo:mount, zoo:rider, zoo:slime]", body.kinds().toString());
        CreatureData.seat(mount, new ArrayList<>());
        assertFalse(mount.hasKey("Passengers"), "what the game wrote there is gone too");
    }

    @Test
    void whatCannotBeWrittenAsATextIsRefused() {
        NBTTagCompound strange = new NBTTagCompound();
        strange.setFloat("Scale", Float.NaN);
        assertNull(CreatureData.textOf(strange, problems));
        assertEquals(1, problems.size(), problems.toString());
        problems.clear();
        NBTTagCompound huge = new NBTTagCompound();
        huge.setIntArray("Map", new int[CreatureData.MAX_LENGTH]);
        assertNull(CreatureData.textOf(huge, problems));
        assertEquals(1, problems.size(), problems.toString());
    }

    @Test
    void aSavedCreatureIsNotChangedByTakingItsText() {
        NBTTagCompound saved = parse("{" + LIFE + KEPT + "}");
        assertNotNull(CreatureData.textOf(saved, problems));
        assertEquals(parse("{" + LIFE + KEPT + "}"), saved);
    }

    private static CreaturePlace place(String name) {
        return new CreaturePlace(name, 1, 2, 3, 0, CreatureSet.once().group(1, CreatureEntry.of(new ResourceLocation("zoo:cow"))).build());
    }

    @Test
    void aNewCaptureReplacesOnlyThePlacesOfAnEarlierOne() {
        Declarations before = Declarations.none();
        for (String name : Arrays.asList("captured_1", "captured_12", "guard", "captured_", "captured_boss", "my_captured_1")) {
            before = before.withCreature(place(name));
        }
        List<String> names = new ArrayList<>();
        CapturedCreatures.replace(before, Arrays.asList(place("captured_1"))).creatures().forEach(p -> names.add(p.name()));
        assertEquals(Arrays.asList("guard", "captured_", "captured_boss", "my_captured_1", "captured_1"), names);
    }

    @Test
    void whatStandsOnAHalfBlockIsAboveIt() {
        Box box = Box.between(0, 4, 0, 5, 9, 5);
        assertEquals(5, CapturedCreatures.layer(5, box));
        assertEquals(6, CapturedCreatures.layer(5.5, box));
        assertEquals(6, CapturedCreatures.layer(5.875, box), "soul sand");
        assertEquals(4, CapturedCreatures.layer(3, box), "feet below the box");
        assertEquals(9, CapturedCreatures.layer(9.9, box), "no layer above it");
    }

    @Test
    void theAnswerCountsInPlainWords() {
        assertEquals("2 creatures and 1 other entity left out", CapturedCreatures.leftOut(2, 1));
        assertEquals("1 creature and 0 other entities left out", CapturedCreatures.leftOut(1, 0));
    }
}
