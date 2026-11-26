package com.mahghuuuls.structureabstractions.meter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * Test-only server tick meter. It depends on nothing, so a test runtime can measure the same route
 * with and without the library. Each server tick is timed from Forge's tick start to its end with
 * {@link System#nanoTime()}; {@code /sameter reset} starts a new measurement and
 * {@code /sameter report} prints the ticks measured since. It also counts the chunks the server
 * loads or generates from its start, and how many of them were loaded while the library's code
 * (not this meter's or the pilot's) was on the call stack, with up to ten examples; the same count
 * for the pilot's code shows that the stack check finds a caller that does load chunks. Not for
 * release.
 */
@Mod(modid = StructureAbstractionsMeterMod.MOD_ID, name = "Structure Abstractions Meter", version = "1.0.0", acceptableRemoteVersions = "*")
public class StructureAbstractionsMeterMod {

    public static final String MOD_ID = "structureabstractionsmeter";

    private static final int WORST = 5;
    private static final int SAMPLES = 10;

    private long[] durations = new long[1 << 12];
    private int[] tickNumbers = new int[1 << 12];
    private int count;
    private long started = -1;
    private MinecraftServer server;
    private int chunkLoads;
    private int libraryChunkLoads;
    private int pilotChunkLoads;
    private final List<String> libraryChunkSamples = new ArrayList<>();

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(this);
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        server = event.getServer();
        event.registerServerCommand(new MeterCommand());
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            started = System.nanoTime();
            return;
        }
        if (started < 0) {
            return;
        }
        if (count == durations.length) {
            durations = Arrays.copyOf(durations, count * 2);
            tickNumbers = Arrays.copyOf(tickNumbers, count * 2);
        }
        durations[count] = System.nanoTime() - started;
        // Minecraft raises its tick counter after the start event, so this is the number of the tick just timed.
        tickNumbers[count] = server == null ? count : server.getTickCounter();
        count++;
        started = -1;
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load event) {
        if (event.getWorld().isRemote) {
            return;
        }
        chunkLoads++;
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();
        int library = StackCheck.libraryFrame(stack);
        if (library >= 0) {
            libraryChunkLoads++;
            if (libraryChunkSamples.size() < SAMPLES) {
                libraryChunkSamples.add(event.getChunk().x + "," + event.getChunk().z + " via " + stack[library].getClassName() + "." + stack[library].getMethodName());
            }
        } else if (StackCheck.pilotFrame(stack)) {
            pilotChunkLoads++;
        }
    }

    /** The chunk line: chunks loaded since the server started, and those loaded with the library on the stack. */
    String chunkReport() {
        return "meter chunks: loaded since the server started " + chunkLoads + "; with the library on the call stack " + libraryChunkLoads
                + "; with only the pilot on the call stack " + pilotChunkLoads
                + (libraryChunkSamples.isEmpty() ? "" : "; " + String.join("; ", libraryChunkSamples));
    }

    /** The report line: count, mean, 50th, 90th and 99th percentile, maximum and the worst ticks. */
    String report() {
        if (count == 0) {
            return "meter: no ticks measured since the reset";
        }
        long[] sorted = Arrays.copyOf(durations, count);
        Arrays.sort(sorted);
        long sum = 0;
        for (long d : sorted) {
            sum += d;
        }
        Integer[] order = new Integer[count];
        for (int i = 0; i < count; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Long.compare(durations[b], durations[a]));
        StringBuilder worst = new StringBuilder();
        for (int i = 0; i < Math.min(WORST, count); i++) {
            worst.append(i == 0 ? "" : ", ").append("tick ").append(tickNumbers[order[i]]).append(' ').append(ms(durations[order[i]]));
        }
        return "meter: ticks " + count + "; mean " + ms(sum / count) + "; p50 " + ms(StackCheck.rank(sorted, 50)) + "; p90 " + ms(StackCheck.rank(sorted, 90))
                + "; p99 " + ms(StackCheck.rank(sorted, 99)) + "; max " + ms(sorted[count - 1]) + "; worst " + worst;
    }

    private static String ms(long nanos) {
        return String.format(java.util.Locale.ROOT, "%.3f ms", nanos / 1_000_000.0);
    }

    private final class MeterCommand extends CommandBase {
        @Override
        public String getName() {
            return "sameter";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/sameter reset|report";
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length == 1 && args[0].equals("reset")) {
                count = 0;
                sender.sendMessage(new TextComponentString("meter: reset at tick " + server.getTickCounter()));
            } else if (args.length == 1 && args[0].equals("report")) {
                sender.sendMessage(new TextComponentString(report()));
                sender.sendMessage(new TextComponentString(chunkReport()));
            } else {
                throw new CommandException(getUsage(sender));
            }
        }
    }
}
