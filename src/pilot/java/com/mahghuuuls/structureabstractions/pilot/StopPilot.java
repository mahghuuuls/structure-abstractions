package com.mahghuuuls.structureabstractions.pilot;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.storage.ThreadedFileIOBase;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * Brings a server to the moments at which a kill is interesting, for checks of what a request
 * answers after the next start. Switched on with {@link RequestPilot}; {@code /pilotstop}:
 * <ul>
 * <li>{@code save <dimension> <x> <z>} writes the one chunk of that column to the disk and waits for it;</li>
 * <li>{@code othersave <dimension> <x> <z>} does the same on another thread, as the game does after Ctrl+C;</li>
 * <li>{@code hold <seconds>} keeps the game's chunk writer busy, so a save asks for chunk writes that a kill then cuts off;</li>
 * <li>{@code slow <seconds>} makes the next pilot block that fails on purpose wait instead, inside the build;</li>
 * <li>{@code unload <dimension>} unloads a dimension without a player; the log says when it is gone;</li>
 * <li>{@code watch <x> <z>} logs each save of the overworld's chunk of that column, with the thread and whether its data holds the library's stamps;</li>
 * <li>{@code later <seconds>} writes a log line after that time;</li>
 * <li>{@code crash} crashes the server in the next tick.</li>
 * </ul>
 */
public final class StopPilot extends CommandBase {

    private static int slowSeconds;
    private static boolean crash;
    private static volatile ChunkPos watched;

    /** Waits inside the build when {@code slow} was asked for; false when it was not. */
    static boolean waitInsideBuild(World world) {
        if (slowSeconds == 0) {
            return false;
        }
        long millis = slowSeconds * 1000L;
        slowSeconds = 0;
        StructureAbstractionsPilotMod.LOG.info("pilot waits inside a build");
        pause(millis);
        StructureAbstractionsPilotMod.LOG.info("pilot goes on with the build");
        return true;
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (crash) {
            throw new IllegalStateException("the pilot crashes the server on purpose");
        }
    }

    @SubscribeEvent
    public static void onWorldUnload(WorldEvent.Unload event) {
        if (!event.getWorld().isRemote) {
            StructureAbstractionsPilotMod.LOG.info("pilot saw dimension " + event.getWorld().provider.getDimension() + " unload");
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onChunkSave(ChunkDataEvent.Save event) {
        if (!event.getWorld().isRemote && event.getWorld().provider.getDimension() == 0 && event.getChunk().getPos().equals(watched)) {
            // Straight to the console: after Ctrl+C the game's log stops before the chunks are saved.
            PrintStream console = new PrintStream(new FileOutputStream(FileDescriptor.out), true);
            console.println("pilot saw chunk " + watched + " saved on thread " + Thread.currentThread().getName() + ", stamps "
                    + event.getData().getCompoundTag("StructureAbstractionsBuilds"));
        }
    }

    @Override
    public String getName() {
        return "pilotstop";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/pilotstop <save <dimension> <x> <z>|othersave <dimension> <x> <z>|hold <seconds>|slow <seconds>|unload <dimension>|watch <x> <z>|later <seconds>|crash>";
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        String what = args.length == 0 ? "" : args[0];
        if (args.length != (what.endsWith("save") ? 4 : what.equals("watch") ? 3 : what.equals("crash") ? 1 : 2)) {
            throw new WrongUsageException(getUsage(sender));
        }
        int number = what.equals("crash") ? 0 : parseInt(args[1]);
        switch (what) {
            case "save":
                save(server.getWorld(number), parseInt(args[2]) >> 4, parseInt(args[3]) >> 4);
                break;
            case "othersave":
                int chunkX = parseInt(args[2]) >> 4;
                int chunkZ = parseInt(args[3]) >> 4;
                Thread other = new Thread(() -> {
                    try {
                        save(server.getWorld(number), chunkX, chunkZ);
                    } catch (CommandException e) {
                        StructureAbstractionsPilotMod.LOG.warn(e.getMessage());
                    }
                }, "pilot other save");
                other.start();
                try {
                    other.join();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                break;
            case "hold":
                ThreadedFileIOBase.getThreadedIOInstance().queueIO(() -> {
                    pause(number * 1000L);
                    return false;
                });
                break;
            case "slow":
                slowSeconds = number;
                break;
            case "unload":
                // A dimension that keeps its spawn loaded never unloads; Cleanroom turns that on for every registered one.
                server.getWorld(number).provider.getDimensionType().setLoadSpawn(false);
                DimensionManager.unloadWorld(number);
                break;
            case "watch":
                watched = new ChunkPos(number >> 4, parseInt(args[2]) >> 4);
                break;
            case "later":
                Thread thread = new Thread(() -> {
                    pause(number * 1000L);
                    StructureAbstractionsPilotMod.LOG.info("pilot waited " + number + " seconds");
                }, "pilot later");
                thread.setDaemon(true);
                thread.start();
                break;
            case "crash":
                crash = true;
                break;
            default:
                throw new WrongUsageException(getUsage(sender));
        }
        sender.sendMessage(new TextComponentString("pilot stop " + buildString(args, 0) + ": done"));
    }

    private static void save(WorldServer world, int chunkX, int chunkZ) throws CommandException {
        Chunk chunk = world.getChunkProvider().getLoadedChunk(chunkX, chunkZ);
        if (chunk == null) {
            throw new CommandException("pilot: chunk " + chunkX + " " + chunkZ + " is not loaded");
        }
        try {
            world.getChunkProvider().chunkLoader.saveChunk(world, chunk);
            ThreadedFileIOBase.getThreadedIOInstance().waitForFinish();
        } catch (Exception e) {
            throw new CommandException("pilot: " + e);
        }
    }
}
