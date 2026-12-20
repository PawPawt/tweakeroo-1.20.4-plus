package fi.dy.masa.tweakeroo.network;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.Identifier;

import fi.dy.masa.tweakeroo.Tweakeroo;
import fi.dy.masa.tweakeroo.data.EntityDataManager;

/** Servux network protocol 1 over Fabric's pre-1.20.5 play channel API. */
public final class ServuxTweaksHandler
{
    public static final Identifier CHANNEL_ID = new Identifier("servux", "tweaks");
    private static final ServuxTweaksHandler INSTANCE = new ServuxTweaksHandler();
    private static final int MAX_FAILURES = 4;
    private static final int MAX_PAYLOAD = 64 << 20;
    private static final int SEND_SLICE = 32767 - 6;
    private boolean registered;
    private boolean listening;
    private int failures;
    private PacketByteBuf pending;
    private int expectedSize;
    private long lastPart;

    private ServuxTweaksHandler() {}
    public static ServuxTweaksHandler getInstance() { return INSTANCE; }
    public Identifier getPayloadChannel() { return CHANNEL_ID; }

    public void registerPlayReceiver()
    {
        if (!registered)
        {
            registered = ClientPlayNetworking.registerGlobalReceiver(CHANNEL_ID, (client, handler, buf, response) ->
            {
                // The network thread owns buf. Don't retain or use its storage on the render thread.
                byte[] bytes = new byte[buf.readableBytes()];
                buf.readBytes(bytes);
                client.execute(() ->
                {
                    if (!listening || client.getNetworkHandler() != handler) return;
                    PacketByteBuf copy = new PacketByteBuf(Unpooled.wrappedBuffer(bytes));
                    ServuxTweaksPacket packet = null;
                    try
                    {
                        packet = ServuxTweaksPacket.fromPacket(copy);
                        if (packet != null) decodeClientData(CHANNEL_ID, packet);
                    }
                    catch (RuntimeException e)
                    {
                        clearParts();
                        Tweakeroo.LOGGER.warn("Invalid Servux tweaks data", e);
                    }
                    finally
                    {
                        if (packet != null) packet.clear();
                        copy.release();
                    }
                });
            });
            if (!registered) Tweakeroo.LOGGER.warn("Servux tweaks channel already registered by another handler");
        }
        listening = registered;
    }

    public void unregisterPlayReceiver()
    {
        // Ignore packets while disabled, but retain Fabric's registration until the next connection.
        listening = false;
        clearParts();
    }

    public boolean isPlayRegistered(Identifier id) { return CHANNEL_ID.equals(id) && registered; }

    public void decodeClientData(Identifier channel, ServuxTweaksPacket packet)
    {
        if (!CHANNEL_ID.equals(channel)) return;
        EntityDataManager manager = EntityDataManager.getInstance();
        switch (packet.getType())
        {
            case PACKET_S2C_METADATA -> manager.receiveServuxMetadata(packet.getCompound());
            case PACKET_S2C_BLOCK_NBT_RESPONSE_SIMPLE -> manager.handleBlockEntityData(packet.getPos(), packet.getCompound(), null);
            case PACKET_S2C_ENTITY_NBT_RESPONSE_SIMPLE -> manager.handleEntityData(packet.getEntityId(), packet.getCompound());
            case PACKET_S2C_NBT_RESPONSE_DATA -> receiveSlice(packet.getBuffer());
            default -> Tweakeroo.LOGGER.warn("Unhandled Servux packet type {}", packet.getType());
        }
    }

    private void receiveSlice(PacketByteBuf part)
    {
        long now = System.nanoTime();
        if (pending != null && now - lastPart > 30_000_000_000L) clearParts();
        lastPart = now;
        if (pending == null)
        {
            expectedSize = part.readVarInt();
            if (expectedSize <= 0 || expectedSize > MAX_PAYLOAD) throw new IllegalArgumentException("Servux payload length");
            pending = new PacketByteBuf(Unpooled.buffer(Math.min(expectedSize, 32768), expectedSize));
        }
        if (part.readableBytes() > expectedSize - pending.writerIndex()) throw new IllegalArgumentException("Servux data overrun");
        pending.writeBytes(part);
        if (pending.writerIndex() == expectedSize)
        {
            try
            {
                int id = pending.readVarInt();
                if (pending.readNbt(NbtSizeTracker.of(MAX_PAYLOAD)) instanceof NbtCompound nbt)
                    EntityDataManager.getInstance().handleBulkEntityData(id, nbt);
            }
            finally { clearParts(); }
        }
    }

    private void clearParts()
    {
        if (pending != null) pending.release();
        pending = null;
        expectedSize = 0;
    }

    public void reset(Identifier channel)
    {
        if (CHANNEL_ID.equals(channel))
        {
            clearParts();
            failures = 0;
            listening = false;
        }
    }

    public void resetFailures(Identifier channel)
    {
        if (CHANNEL_ID.equals(channel)) failures = 0;
    }

    public void encodeClientData(ServuxTweaksPacket packet)
    {
        if (!registered || !listening || MinecraftClient.getInstance().getNetworkHandler() == null ||
                !ClientPlayNetworking.canSend(CHANNEL_ID))
        {
            if (failures++ > MAX_FAILURES)
            {
                unregisterPlayReceiver();
                EntityDataManager.getInstance().onPacketFailure();
            }
            return;
        }
        failures = 0;
        if (packet.getType() == ServuxTweaksPacket.Type.PACKET_C2S_NBT_RESPONSE_START)
        {
            PacketByteBuf data = PacketByteBufs.create();
            try
            {
                data.writeVarInt(packet.getTransactionId());
                data.writeNbt(packet.getCompound());
                int length = data.readableBytes();
                while (data.isReadable())
                {
                    PacketByteBuf slice = PacketByteBufs.create();
                    slice.writeVarInt(ServuxTweaksPacket.Type.PACKET_C2S_NBT_RESPONSE_DATA.get());
                    if (data.readerIndex() == 0) slice.writeVarInt(length);
                    slice.writeBytes(data, Math.min(SEND_SLICE, data.readableBytes()));
                    ClientPlayNetworking.send(CHANNEL_ID, slice);
                }
            }
            finally { data.release(); }
        }
        else
        {
            PacketByteBuf data = PacketByteBufs.create();
            packet.toPacket(data);
            ClientPlayNetworking.send(CHANNEL_ID, data);
        }
    }
}
