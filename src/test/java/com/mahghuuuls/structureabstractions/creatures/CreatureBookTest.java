package com.mahghuuuls.structureabstractions.creatures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.ChunkPos;

class CreatureBookTest {

    private static final UUID A = new UUID(1, 2);
    private static final UUID B = new UUID(-3, -4);

    private static CreatureMark mark(int chunkX, int chunkZ, int number) {
        return mark(chunkX, chunkZ, number, 3, 1);
    }

    private static CreatureMark mark(int chunkX, int chunkZ, int number, int group, int creature) {
        NBTTagCompound t = new NBTTagCompound();
        t.setInteger("dimension", -1);
        t.setLong("placement", 1L << 40);
        t.setString("place", "guard#2");
        t.setIntArray("chunk", new int[] { chunkX, chunkZ });
        t.setInteger("number", number);
        t.setInteger("group", group);
        t.setInteger("creature", creature);
        return CreatureMark.read(t);
    }

    private static CreatureBook again(CreatureBook book) {
        CreatureBook out = new CreatureBook("again");
        out.readFromNBT(book.writeToNBT(new NBTTagCompound()));
        return out;
    }

    @Test
    void notesOnlyCreaturesThatAreNotAtHome() {
        CreatureBook book = new CreatureBook("test");
        book.isAt(A, mark(-5, 7, 0), -5, 7);
        assertNull(book.where(A));
        assertFalse(book.isDirty(), "nothing to save for a creature at home");
        book.isAt(A, mark(-5, 7, 0), -5, 8);
        assertTrue(book.isDirty());
        assertEquals(new ChunkPos(-5, 8), again(book).where(A));
        book.setDirty(false);
        book.isAt(A, mark(-5, 7, 0), -5, 8);
        assertFalse(book.isDirty(), "nothing new");
        book.isAt(A, mark(-5, 7, 0), -5, 7);
        assertNull(book.where(A));
        assertTrue(book.isDirty());
    }

    @Test
    void aStoppedStructureStaysStopped() {
        CreatureBook book = new CreatureBook("test");
        assertFalse(book.isStopped("3 a:tower 1 2 3"));
        assertTrue(book.stop("3 a:tower 1 2 3"));
        assertTrue(book.isDirty());
        book.setDirty(false);
        assertFalse(book.stop("3 a:tower 1 2 3"), "stopped already");
        assertFalse(book.isDirty());
        book = again(again(book));
        assertTrue(book.isStopped("3 a:tower 1 2 3"));
        assertFalse(book.isStopped("3 a:tower 1 2 4"), "another structure with the same number");
        book.readFromNBT(new NBTTagCompound());
        assertFalse(book.isStopped("3 a:tower 1 2 3"));
    }

    @Test
    void keepsNewsInTheirOrderForEachChunkUntilTheyAreTaken() {
        CreatureBook book = new CreatureBook("test");
        book.keep(new CreatureBook.News(CreatureBook.Event.SEEN, A, mark(-5, 7, 4)));
        book.keep(new CreatureBook.News(CreatureBook.Event.SEEN, B, mark(-5, 7, 5)));
        book.keep(new CreatureBook.News(CreatureBook.Event.SEEN, A, mark(-5, 7, 4)));
        book.keep(new CreatureBook.News(CreatureBook.Event.TAKEN, A, mark(-5, 7, 4)));
        book.keep(new CreatureBook.News(CreatureBook.Event.GONE, B, mark(1, 1, 0)));
        book = again(book);
        List<CreatureBook.News> here = book.take(-5, 7);
        assertEquals(3, here.size(), "the same news about one creature is kept once");
        assertEquals(CreatureBook.Event.SEEN, here.get(0).event);
        assertEquals(B, here.get(1).id);
        assertEquals(CreatureBook.Event.TAKEN, here.get(2).event);
        CreatureMark mark = here.get(2).mark;
        assertEquals("-1 1099511627776 guard#2 -5 7 4 3 1",
                mark.dimension + " " + mark.placement + " " + mark.place + " " + mark.chunkX + " " + mark.chunkZ + " " + mark.number + " " + mark.group + " " + mark.creature);
        assertTrue(book.take(-5, 7).isEmpty());
        assertEquals(1, again(book).take(1, 1).size());
    }

    @Test
    void aCreatureThatGoesAndComesAgainAndAgainIsKeptOnce() {
        CreatureBook book = new CreatureBook("test");
        for (int i = 0; i < 5; i++) {
            book.keep(new CreatureBook.News(CreatureBook.Event.GONE, A, mark(-5, 7, 4)));
            book.keep(new CreatureBook.News(CreatureBook.Event.GONE, B, mark(-5, 7, 5)));
            book.setDirty(false);
            book.keep(new CreatureBook.News(CreatureBook.Event.SEEN, A, mark(-5, 7, 4)));
            assertTrue(book.isDirty());
        }
        List<CreatureBook.News> here = book.take(-5, 7);
        assertEquals(2, here.size());
        assertEquals(CreatureBook.Event.GONE, here.get(0).event);
        assertEquals(B, here.get(0).id);
        assertEquals(CreatureBook.Event.SEEN, here.get(1).event);
        // A corpse that nobody takes loads again and again.
        for (int i = 0; i < 5; i++) {
            book.keep(new CreatureBook.News(CreatureBook.Event.SEEN_DEAD, A, mark(-5, 7, 4)));
            book.keep(new CreatureBook.News(CreatureBook.Event.GONE, A, mark(-5, 7, 4)));
        }
        here = book.take(-5, 7);
        assertEquals(2, here.size());
        assertEquals(CreatureBook.Event.SEEN_DEAD, here.get(0).event, "its number counts");
        assertEquals(CreatureBook.Event.GONE, here.get(1).event);
        // What Peaceful took is owed until the place hears that it is there after all.
        book.keep(new CreatureBook.News(CreatureBook.Event.TAKEN, A, mark(-5, 7, 4)));
        book.keep(new CreatureBook.News(CreatureBook.Event.SEEN, A, mark(-5, 7, 4)));
        assertEquals(2, book.take(-5, 7).size());
        book.keep(new CreatureBook.News(CreatureBook.Event.TAKEN, A, mark(-5, 7, 4)));
        book.keep(new CreatureBook.News(CreatureBook.Event.SEEN, A, mark(-5, 7, 4)));
        book.keep(new CreatureBook.News(CreatureBook.Event.TAKEN, A, mark(-5, 7, 4)));
        assertEquals(3, book.take(-5, 7).size(), "taken a second time");
    }

    /** One group with one kind of creature. */
    private static PlaceState.Menu menu(int total, int mostAlive) {
        return new PlaceState.Menu() {
            @Override
            public boolean returns() {
                return true;
            }

            @Override
            public int total() {
                return total;
            }

            @Override
            public int mostAlive() {
                return mostAlive;
            }

            @Override
            public int leastWait() {
                return 20;
            }

            @Override
            public int mostWait() {
                return 20;
            }

            @Override
            public int groups() {
                return 1;
            }

            @Override
            public int weight(int g) {
                return 1;
            }

            @Override
            public int creatures(int g) {
                return 1;
            }

            @Override
            public boolean exists(int g, int c) {
                return true;
            }

            @Override
            public int least(int g, int c) {
                return 1;
            }

            @Override
            public int most(int g, int c) {
                return 2;
            }
        };
    }

    /** What the place does with something that happened. */
    private static void hear(PlaceState s, PlaceState.Menu menu, Random r, CreatureBook.News item) {
        if (item.event == CreatureBook.Event.GONE) {
            s.gone(item.id);
        } else if (item.event == CreatureBook.Event.TAKEN) {
            s.taken(item.id, item.mark.number, item.mark.group, item.mark.creature);
        } else {
            s.seen(menu, r, item.id, item.mark.number, item.mark.group, item.mark.creature, item.event == CreatureBook.Event.SEEN);
        }
    }

    private static PlaceState again(PlaceState s) {
        return new PlaceState(s.made(), s.nextNumber(), s.group(), s.rest(), s.living(), s.owed(), s.waits());
    }

    /**
     * A place whose creatures live and die also while it is not loaded. The place, the book and each creature are saved at times
     * of their own; a crash sets each back to its own last save. Then all creatures are met again, and who is missing counts as gone.
     */
    @Test
    void aPlaceAgreesWithTheWorldAfterEachReturnAndEachCrash() {
        Random r = new Random(93);
        int crashes = 0;
        int away = 0;
        int ended = 0;
        for (int run = 0; run < 3000; run++) {
            PlaceState.Menu menu = menu(1 + r.nextInt(20), 1 + r.nextInt(5));
            PlaceState s = new PlaceState();
            CreatureBook book = new CreatureBook("test");
            PlaceState savedPlace = again(s);
            CreatureBook savedBook = again(book);
            Map<UUID, CreatureMark> living = new LinkedHashMap<>();
            Map<UUID, CreatureMark> savedLiving = new LinkedHashMap<>();
            int crashesHere = 0;
            boolean loaded = true;
            for (int step = 0; step < 300; step++) {
                int next = loaded ? s.next(menu, r, 20) : PlaceState.NONE;
                if (next != PlaceState.NONE) {
                    UUID id = new UUID(r.nextLong(), r.nextLong());
                    living.put(id, mark(-5, 7, s.nextNumber(), s.group(), next));
                    s.count(next, id);
                }
                for (UUID id : new ArrayList<>(living.keySet())) {
                    int luck = r.nextInt(20);
                    if (luck < 2) {
                        CreatureBook.News item = new CreatureBook.News(luck == 0 ? CreatureBook.Event.GONE : CreatureBook.Event.TAKEN, id, living.remove(id));
                        if (loaded) {
                            hear(s, menu, r, item);
                        } else {
                            book.keep(item);
                            away++;
                        }
                    } else if (luck < 5) {
                        savedLiving.put(id, living.get(id));
                    } else if (luck == 5 && !loaded) {
                        // Caught and let go, or its player logs out and in.
                        book.keep(new CreatureBook.News(CreatureBook.Event.GONE, id, living.get(id)));
                        book.keep(new CreatureBook.News(CreatureBook.Event.SEEN, id, living.get(id)));
                    }
                }
                if (r.nextInt(3) == 0) {
                    savedLiving.keySet().retainAll(living.keySet());
                }
                if (loaded && r.nextInt(5) == 0) {
                    savedPlace = again(s);
                }
                if (r.nextInt(5) == 0) {
                    savedBook = again(book);
                }
                boolean crash = r.nextInt(60) == 0;
                if (crash) {
                    crashes++;
                    crashesHere++;
                    s = again(savedPlace);
                    book = again(savedBook);
                    living = new LinkedHashMap<>(savedLiving);
                    loaded = false;
                } else if (loaded && r.nextInt(6) == 0) {
                    savedPlace = again(s);
                    s = again(s);
                    loaded = false;
                }
                if (!loaded && (crash || r.nextInt(4) == 0)) {
                    loaded = true;
                    for (CreatureBook.News item : book.take(-5, 7)) {
                        hear(s, menu, r, item);
                    }
                    for (Map.Entry<UUID, CreatureMark> one : living.entrySet()) {
                        hear(s, menu, r, new CreatureBook.News(CreatureBook.Event.SEEN, one.getKey(), one.getValue()));
                    }
                    if (crash) {
                        for (UUID id : s.ids()) {
                            if (!living.containsKey(id)) {
                                s.gone(id);
                            }
                        }
                    }
                }
                if (loaded) {
                    assertEquals(living.keySet(), new HashSet<>(s.ids()), "who lives, run " + run + ", step " + step);
                    Set<Integer> numbers = new HashSet<>();
                    for (CreatureMark mark : living.values()) {
                        assertTrue(numbers.add(mark.number), "a number twice, run " + run);
                        assertTrue(mark.number < s.nextNumber(), "a number that will come again, run " + run);
                    }
                    assertTrue(crashesHere > 0 || s.made() <= menu.total(), "more than the total without a crash, run " + run);
                }
            }
            ended += loaded && s.made() >= menu.total() ? 1 : 0;
        }
        assertTrue(crashes > 5000 && away > 5000 && ended > 1500, crashes + " crashes, " + away + " heard later, " + ended + " came to their end");
    }
}
