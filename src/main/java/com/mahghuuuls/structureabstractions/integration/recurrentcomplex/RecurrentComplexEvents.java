package com.mahghuuuls.structureabstractions.integration.recurrentcomplex;

import ivorius.reccomplex.events.StructureGenerationEventLite;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * The Recurrent Complex event handlers, registered only while the adapter is active. They only
 * forward the event's data to {@link RecurrentComplexHooks}.
 */
public final class RecurrentComplexEvents {

    /**
     * Asked at the lowest priority, so a structure another handler cancelled at a higher priority
     * is not seen or recorded.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onSuggest(StructureGenerationEventLite.Suggest event) {
        if (!RecurrentComplexHooks.active()) {
            return;
        }
        if (RecurrentComplexHooks.cancel(event.getWorld(), event.getStructureName(), event.getBoundingBox())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onPre(StructureGenerationEventLite.Pre event) {
        if (!RecurrentComplexHooks.active()) {
            return;
        }
        RecurrentComplexHooks.record(event.getWorld(), event.getStructureName(), event.getBoundingBox());
    }
}
