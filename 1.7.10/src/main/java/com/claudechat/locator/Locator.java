package com.claudechat.locator;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.NetworkCheckHandler;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

/**
 * Player Locator: every player with the mod sees where the others are (direction, distance, height,
 * dimension) in a small HUD list. No items or cost. Needed on the server and on each client.
 */
@Mod(modid = Locator.MODID, name = "Player Locator", version = Locator.VERSION, acceptedMinecraftVersions = "[1.7.10]")
public class Locator {
    public static final String MODID = "playerlocator";
    public static final String VERSION = "1.0.0";

    @SidedProxy(clientSide = "com.claudechat.locator.ClientProxy", serverSide = "com.claudechat.locator.CommonProxy")
    public static CommonProxy proxy;
    public static SimpleNetworkWrapper net;
    public static volatile boolean remoteServerHasMod;
    /** Players whose client has the mod (only they get packets). */
    static final Set<UUID> WITH_MOD = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    private int timer;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent e) {
        net = NetworkRegistry.INSTANCE.newSimpleChannel("plocator");
        net.registerMessage(HelloHandler.class, Msg.class, 0, Side.SERVER);
        net.registerMessage(ListHandler.class, Msg.class, 1, Side.CLIENT);
        FMLCommonHandler.instance().bus().register(this);
        proxy.preInit();
    }

    @Mod.EventHandler
    public void stopped(FMLServerStoppedEvent e) { WITH_MOD.clear(); }

    @NetworkCheckHandler
    public boolean check(Map<String, String> mods, Side remote) {
        if (remote == Side.SERVER) remoteServerHasMod = mods != null && mods.containsKey(MODID);
        return true;
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent e) { WITH_MOD.remove(e.player.func_110124_au()); }

    /** Twice a second: send everyone's position to every player that has the mod. */
    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || ++timer < 10) return;
        timer = 0;
        MinecraftServer srv = MinecraftServer.func_71276_C();
        if (srv == null || WITH_MOD.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (Object o : srv.func_71203_ab().field_72404_b) {
            if (!(o instanceof EntityPlayerMP)) continue;
            EntityPlayerMP p = (EntityPlayerMP) o;
            sb.append(p.func_110124_au()).append('\t').append(p.func_70005_c_().replace('\t', ' ')).append('\t').append(p.field_71093_bK).append('\t')
              .append(Math.round(p.field_70165_t * 10) / 10.0).append('\t').append(Math.round(p.field_70163_u * 10) / 10.0).append('\t')
              .append(Math.round(p.field_70161_v * 10) / 10.0).append('\n');
        }
        Msg m = new Msg(sb.toString());
        for (Object o : srv.func_71203_ab().field_72404_b)
            if (o instanceof EntityPlayerMP && WITH_MOD.contains(((EntityPlayerMP) o).func_110124_au())) net.sendTo(m, (EntityPlayerMP) o);
    }

    public static class Msg implements IMessage {
        public String data = "";
        public Msg() {}
        public Msg(String d) { data = d; }
        @Override public void fromBytes(ByteBuf b) { data = ByteBufUtils.readUTF8String(b); }
        @Override public void toBytes(ByteBuf b) { ByteBufUtils.writeUTF8String(b, data); }
    }

    /** Client -> server "I have the mod". */
    public static class HelloHandler implements IMessageHandler<Msg, IMessage> {
        @Override public IMessage onMessage(Msg m, MessageContext ctx) {
            EntityPlayerMP p = ctx.getServerHandler().field_147369_b;
            if (p != null) WITH_MOD.add(p.func_110124_au());
            return null;
        }
    }

    /** Server -> client: everyone's positions. */
    public static class ListHandler implements IMessageHandler<Msg, IMessage> {
        @Override public IMessage onMessage(Msg m, MessageContext ctx) { proxy.onList(m.data); return null; }
    }
}
