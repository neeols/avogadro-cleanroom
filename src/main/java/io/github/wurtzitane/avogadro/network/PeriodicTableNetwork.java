package io.github.wurtzitane.avogadro.network;

import io.github.wurtzitane.avogadro.item.PeriodicTableItem;
import io.netty.buffer.ByteBuf;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

/** Synchronizes periodic-table item resizing and transient painting-category pulses. */
public final class PeriodicTableNetwork {

    /** Simple network wrapper channel instance for periodic table network messages. */
    private static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel("avogadro_table");

    private PeriodicTableNetwork() {}

    /** Registers network message handlers and packet channels on the server side. */
    public static void register() {
        CHANNEL.registerMessage(ResizeHandler.class, ResizeRequest.class, 0, Side.SERVER);
        CHANNEL.registerMessage(FlashRequestHandler.class, FlashRequest.class, 1, Side.SERVER);
        CHANNEL.registerMessage(FlashClientHandler.class, FlashEvent.class, 2, Side.CLIENT);
    }

    /** Requests a shared painting pulse; every receiving client chooses its own visual settings. */
    public static void requestCategoryFlash(io.github.wurtzitane.avogadro.entity.PeriodicTableEntity table,
            String category) {
        CHANNEL.sendToServer(new FlashRequest(table, category));
    }

    /** Small transient event. Colors, duration and repeat count never travel over the network. */
    public static class CategoryPulse implements IMessage {
        private int entityId, dimension;
        private java.util.UUID uuid;
        private String category;
        private boolean valid;

        public CategoryPulse() {}

        CategoryPulse(io.github.wurtzitane.avogadro.entity.PeriodicTableEntity table, String category) {
            entityId = table.getEntityId();
            dimension = table.dimension;
            uuid = table.getUniqueID();
            this.category = category;
            valid = validCategory(category);
        }

        @Override
        public void toBytes(ByteBuf buffer) {
            buffer.writeInt(entityId).writeInt(dimension).writeLong(uuid.getMostSignificantBits())
                    .writeLong(uuid.getLeastSignificantBits());
            net.minecraftforge.fml.common.network.ByteBufUtils.writeUTF8String(buffer, category);
        }

        @Override
        public void fromBytes(ByteBuf buffer) {
            valid = false;
            if (buffer.readableBytes() < 25 || buffer.readableBytes() > 90)
                return;
            try {
                entityId = buffer.readInt();
                dimension = buffer.readInt();
                uuid = new java.util.UUID(buffer.readLong(), buffer.readLong());
                category = net.minecraftforge.fml.common.network.ByteBufUtils.readUTF8String(buffer);
                valid = buffer.readableBytes() == 0 && validCategory(category);
            } catch (RuntimeException malformed) {
                valid = false;
            }
        }
    }

    /** Client request, with a distinct wire ID from the server event. */
    public static final class FlashRequest extends CategoryPulse {
        public FlashRequest() {}

        private FlashRequest(io.github.wurtzitane.avogadro.entity.PeriodicTableEntity table, String category) {
            super(table, category);
        }
    }

    /** Server-validated pulse delivered to clients tracking this painting. */
    public static final class FlashEvent extends CategoryPulse {
        public FlashEvent() {}

        private FlashEvent(io.github.wurtzitane.avogadro.entity.PeriodicTableEntity table, String category) {
            super(table, category);
        }
    }

    private static boolean validCategory(String category) {
        return category != null && category.length() <= 32 && io.github.wurtzitane.avogadro.api.ElementCatalog
                .elements().stream().anyMatch(element -> category.equals(element.category()));
    }

    /** Validates the live painting and reach on the server before notifying its observers. */
    public static final class FlashRequestHandler implements IMessageHandler<FlashRequest, IMessage> {
        private static final java.util.Map<EntityPlayerMP, Long> LAST_PULSE = new java.util.WeakHashMap<>();

        @Override
        public IMessage onMessage(FlashRequest message, MessageContext context) {
            CategoryPulse pulse = message;
            if (!pulse.valid)
                return null;
            EntityPlayerMP player = context.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                if (player.isDead || player.dimension != pulse.dimension)
                    return;
                var entity = player.world.getEntityByID(pulse.entityId);
                if (!(entity instanceof io.github.wurtzitane.avogadro.entity.PeriodicTableEntity table) || table.isDead
                        || !table.getUniqueID().equals(pulse.uuid))
                    return;
                var eye = player.getPositionEyes(1);
                double reach = Math
                        .clamp(player.getEntityAttribute(net.minecraft.entity.player.EntityPlayer.REACH_DISTANCE)
                                .getAttributeValue(), 0, 16);
                var end = eye.add(player.getLook(1).scale(reach));
                var hit = table.getEntityBoundingBox().grow(.05).calculateIntercept(eye, end);
                if (hit == null)
                    return;
                var obstacle = player.world.rayTraceBlocks(eye, hit.hitVec, false, true, false);
                if (obstacle != null && obstacle.hitVec.squareDistanceTo(eye) + .01 < hit.hitVec.squareDistanceTo(eye))
                    return;
                long now = System.nanoTime();
                Long previous = LAST_PULSE.get(player);
                if (previous != null && now - previous < 100_000_000L)
                    return;
                LAST_PULSE.put(player, now);
                CHANNEL.sendToAllTracking(new FlashEvent(table, pulse.category), table);
            });
            return null;
        }
    }

    /** Uses the sided proxy so dedicated servers never resolve client rendering classes. */
    public static final class FlashClientHandler implements IMessageHandler<FlashEvent, IMessage> {
        @Override
        public IMessage onMessage(FlashEvent message, MessageContext context) {
            CategoryPulse pulse = message;
            if (pulse.valid)
                io.github.wurtzitane.avogadro.Avogadro.proxy.flashPeriodicTable(pulse.dimension, pulse.entityId,
                        pulse.uuid, pulse.category);
            return null;
        }
    }

    /**
     * Sends a resize request packet to the server for the held periodic table item.
     *
     * @param hand active player hand
     * @param selectedSlot selected hotbar slot index
     * @param direction resize direction (-1 or 1)
     */
    public static void requestResize(EnumHand hand, int selectedSlot, int direction) {
        if (hand != null && selectedSlot >= 0 && selectedSlot < 9 && (direction == -1 || direction == 1))
            CHANNEL.sendToServer(new ResizeRequest(hand, selectedSlot, direction));
    }

    /**
     * Resizes the held periodic table item based on player input, validating hands, hotbar slots, and sneaking state.
     *
     * @param player target player entity
     * @param hand active player hand
     * @param selectedSlot selected hotbar slot index
     * @param direction resize direction (-1 or 1)
     * @return {@code true} if resize was successful, {@code false} otherwise
     */
    public static boolean resizeHeld(EntityPlayerMP player, EnumHand hand, int selectedSlot, int direction) {
        if (player == null || hand == null || player.isDead || !player.isSneaking() || selectedSlot < 0
                || selectedSlot >= 9 || player.inventory.currentItem != selectedSlot
                || (direction != -1 && direction != 1))
            return false;
        ItemStack main = player.getHeldItemMainhand();
        if (hand == EnumHand.OFF_HAND && !main.isEmpty() && main.getItem() == PeriodicTableItem.INSTANCE)
            return false;
        ItemStack held = player.getHeldItem(hand);
        if (held.isEmpty() || held.getItem() != PeriodicTableItem.INSTANCE)
            return false;
        int oldWidth = PeriodicTableItem.width(held);
        int width = PeriodicTableItem.boundedWidth(oldWidth + direction);
        if (width != oldWidth) {
            PeriodicTableItem.setWidth(held, width);
            player.inventory.markDirty();
            player.inventoryContainer.detectAndSendChanges();
            if (player.openContainer != player.inventoryContainer)
                player.openContainer.detectAndSendChanges();
        }
        player.sendStatusMessage(new TextComponentTranslation("avogadro.periodic_table.size", width,
                PeriodicTableItem.heightForWidth(width)), true);
        return true;
    }

    /** Message packet requesting a resize action for the periodic table item. */
    public static final class ResizeRequest implements IMessage {

        /** Target player hand. */
        private EnumHand hand;

        /** Selected hotbar slot index. */
        private int selectedSlot;

        /** Resize direction value (-1 or 1). */
        private int direction;

        /** Flag indicating whether the request payload is valid. */
        private boolean valid;

        /** Default constructor required for network instantiation. */
        public ResizeRequest() {}

        /**
         * Constructs a resize request with specified hand, slot, and direction.
         *
         * @param hand target player hand
         * @param selectedSlot selected hotbar slot index
         * @param direction resize direction (-1 or 1)
         */
        public ResizeRequest(EnumHand hand, int selectedSlot, int direction) {
            this.hand = hand;
            this.selectedSlot = selectedSlot;
            this.direction = direction;
            valid = hand != null && selectedSlot >= 0 && selectedSlot < 9 && (direction == -1 || direction == 1);
        }

        /**
         * Serializes resize request data into a Netty byte buffer.
         *
         * @param buffer target byte buffer
         */
        @Override
        public void toBytes(ByteBuf buffer) {
            buffer.writeByte(hand == EnumHand.MAIN_HAND ? 0 : 1);
            buffer.writeByte(selectedSlot);
            buffer.writeByte(direction);
        }

        /**
         * Deserializes resize request data from a Netty byte buffer.
         *
         * @param buffer source byte buffer
         */
        @Override
        public void fromBytes(ByteBuf buffer) {
            valid = false;
            if (buffer.readableBytes() != 3)
                return;
            int encodedHand = buffer.readUnsignedByte();
            selectedSlot = buffer.readUnsignedByte();
            direction = buffer.readByte();
            hand = encodedHand == 0 ? EnumHand.MAIN_HAND : EnumHand.OFF_HAND;
            valid = encodedHand <= 1 && selectedSlot < 9 && (direction == -1 || direction == 1);
        }
    }

    /** Message handler for incoming resize request packets on the server side. */
    public static final class ResizeHandler implements IMessageHandler<ResizeRequest, IMessage> {

        /**
         * Handles incoming resize requests on the server thread.
         *
         * @param message incoming resize request message
         * @param context message context
         * @return response message, or {@code null}
         */
        @Override
        public IMessage onMessage(ResizeRequest message, MessageContext context) {
            if (!message.valid)
                return null;
            EntityPlayerMP player = context.getServerHandler().player;
            player.getServerWorld()
                    .addScheduledTask(() -> resizeHeld(player, message.hand, message.selectedSlot, message.direction));
            return null;
        }
    }
}
