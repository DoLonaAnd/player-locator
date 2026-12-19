package com.claudechat.locator;

import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;

public class ClientProxy extends CommonProxy {
    private static final String[] ARROWS = { "↑", "↗", "→", "↘", "↓", "↙", "←", "↖" };
    static final class P { String uuid, name; int dim; double x, y, z; }

    private KeyBinding toggle;
    private volatile List<P> list = new ArrayList<P>();
    private volatile long lastList;
    private boolean show = true, helloSent;

    @Override
    public void preInit() {
        toggle = new KeyBinding("位置表示のオン・オフ", 38 /* L */, "Player Locator");
        ClientRegistry.registerKeyBinding(toggle);
        FMLCommonHandler.instance().bus().register(this);
        MinecraftForge.EVENT_BUS.register(this);
    }

    @Override
    public void onList(String data) {
        List<P> l = new ArrayList<P>();
        for (String line : data.split("\n")) {
            String[] f = line.split("\t");
            if (f.length < 6) continue;
            try {
                P p = new P();
                p.uuid = f[0]; p.name = f[1]; p.dim = Integer.parseInt(f[2]);
                p.x = Double.parseDouble(f[3]); p.y = Double.parseDouble(f[4]); p.z = Double.parseDouble(f[5]);
                l.add(p);
            } catch (RuntimeException ignored) {}
        }
        list = l;
        lastList = System.currentTimeMillis();
    }

    private static boolean usable(Minecraft mc) { return mc.func_71356_B() || Locator.remoteServerHasMod; }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.func_71410_x();
        if (mc.field_71439_g == null || mc.field_71441_e == null) return;
        if (!helloSent && usable(mc)) { helloSent = true; Locator.net.sendToServer(new Locator.Msg("hello")); }
        if (toggle.func_151468_f() && mc.field_71462_r == null) {
            show = !show;
            mc.field_71439_g.func_145747_a(new TextComponentString("§b[Player Locator] §f位置表示 " + (show ? "§aオン" : "§cオフ")));
        }
    }

    @SubscribeEvent
    public void onLeave(FMLNetworkEvent.ClientDisconnectionFromServerEvent e) {
        helloSent = false;
        list = new ArrayList<P>();
        Locator.remoteServerHasMod = false;
    }

    static String dimName(int d) {
        switch (d) { case 0: return "地上"; case -1: return "ネザー"; case 1: return "エンド"; default: return "DIM " + d; }
    }

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post e) {
        if (e.getType() != RenderGameOverlayEvent.ElementType.ALL || !show) return;
        Minecraft mc = Minecraft.func_71410_x();
        final EntityPlayer me = mc.field_71439_g;
        if (me == null || mc.field_71474_y.field_74319_N || mc.field_71474_y.field_74330_P) return;
        if (System.currentTimeMillis() - lastList > 5000) return; // no data (server without the mod)
        String myId = String.valueOf(me.func_110124_au());
        final double mx = me.field_70165_t, my = me.field_70163_u, mz = me.field_70161_v;
        final int myDim = me.field_71093_bK;
        List<P> others = new ArrayList<P>();
        for (P p : list) if (!p.uuid.equals(myId)) others.add(p);
        if (others.isEmpty()) return;
        Collections.sort(others, new Comparator<P>() {
            public int compare(P a, P b) {
                if ((a.dim == myDim) != (b.dim == myDim)) return a.dim == myDim ? -1 : 1;
                return Double.compare(d2(a), d2(b));
            }
            double d2(P p) { double dx = p.x - mx, dz = p.z - mz; return dx * dx + dz * dz; }
        });
        FontRenderer font = mc.field_71466_p;
        int w = e.getResolution().func_78326_a();
        List<String> lines = new ArrayList<String>();
        for (P p : others) {
            if (p.dim != myDim) { lines.add("§7・ §f" + p.name + " §8（" + dimName(p.dim) + "）"); continue; }
            double dx = p.x - mx, dy = p.y - my, dz = p.z - mz;
            double flat = Math.sqrt(dx * dx + dz * dz);
            double target = Math.toDegrees(Math.atan2(-dx, dz));
            double rel = ((target - me.field_70177_z) % 360 + 540) % 360 - 180; // -180..180, >0 = right
            String arrow = ARROWS[(int) (((Math.round(rel / 45.0) % 8) + 8) % 8)];
            String h = Math.abs(dy) >= 3 ? (dy > 0 ? " §7▲" : " §7▼") + (int) Math.abs(Math.round(dy)) : "";
            lines.add((Math.abs(rel) <= 15 ? "§a" : "§e") + arrow + " §f" + p.name + " §7" + (int) Math.round(flat) + "m" + h);
        }
        int maxW = 0;
        for (String s : lines) maxW = Math.max(maxW, font.func_78256_a(s));
        int x = w - maxW - 6, y = 4;
        Gui.func_73734_a(x - 3, y - 2, w - 2, y + lines.size() * 10, 0x60000000);
        for (String s : lines) { font.func_175063_a(s, x, y, 0xFFFFFF); y += 10; }
    }
}
