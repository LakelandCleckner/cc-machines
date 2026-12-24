package io.github.lakelandcleckner.ccmachines;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import dan200.computercraft.api.peripheral.PeripheralType;
import net.mehvahdjukaar.supplementaries.common.block.TextHolder;
import net.mehvahdjukaar.supplementaries.common.block.blocks.FaucetBlock;
import net.mehvahdjukaar.supplementaries.common.block.blocks.TurnTableBlock;
import net.mehvahdjukaar.supplementaries.common.block.tiles.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;

import java.util.*;

/** The few Supplementaries blocks worth scripting besides the speaker block and cannon, which have their own support. */
public final class SupplementariesSource implements GenericPeripheral {
    @Override
    public String id() {
        return CcMachines.MODID + ":supplementaries";
    }

    @Override
    public PeripheralType getType() {
        return PeripheralType.ofAdditional("supplementaries");
    }

    // ---- Blackboard: 16x16 pixels. A pixel is a CC colour number; an unpainted one is colors.black, as on the board. ----

    private static final int[] TO_BOARD = new int[16];
    private static final int[] TO_LUA = new int[16];

    static {
        // The board numbers dyes as Minecraft does, except that 0 is unpainted and 1 is white.
        int next = 2;
        TO_BOARD[DyeColor.WHITE.getId()] = 1;
        for (int dye = 0; dye < 16; dye++) if (dye != DyeColor.BLACK.getId() && dye != DyeColor.WHITE.getId()) TO_BOARD[dye] = next++;
        for (int dye = 0; dye < 16; dye++) TO_LUA[TO_BOARD[dye]] = dye;
    }

    @LuaFunction(mainThread = true)
    public static List<List<Integer>> getPixels(BlackboardBlockTile be) {
        List<List<Integer>> rows = new ArrayList<>();
        for (int y = 0; y < 16; y++) {
            List<Integer> row = new ArrayList<>();
            for (int x = 0; x < 16; x++) row.add(1 << TO_LUA[be.getPixel(x, y) & 15]);
            rows.add(row);
        }
        return rows;
    }

    private static byte pixel(Object v) throws LuaException {
        int c = Lua.integer(v, "Colour");
        if (Integer.bitCount(c) != 1 || c > 1 << 15 || c < 1) throw new LuaException("Colour must be one of the colors values");
        return (byte) TO_BOARD[Integer.numberOfTrailingZeros(c)];
    }

    /** A table of 16 rows, top first, each with 16 colours. */
    @LuaFunction(mainThread = true)
    public static void setPixels(BlackboardBlockTile be, Map<?, ?> rows) throws LuaException {
        byte[][] out = new byte[16][16];
        for (int y = 0; y < 16; y++) {
            if (!(rows.get((double) (y + 1)) instanceof Map<?, ?> row)) throw new LuaException("Expected 16 rows of 16 colours");
            for (int x = 0; x < 16; x++) out[x][y] = pixel(row.get((double) (x + 1)));
        }
        be.setPixels(out);
        Lua.sync(be);
    }

    @LuaFunction(mainThread = true)
    public static void setPixel(BlackboardBlockTile be, int x, int y, int colour) throws LuaException {
        be.setPixel(Lua.between(x, 1, 16, "x") - 1, Lua.between(y, 1, 16, "y") - 1, pixel((double) colour));
        Lua.sync(be);
    }

    @LuaFunction(mainThread = true)
    public static void clear(BlackboardBlockTile be) {
        be.clearPixels();
        Lua.sync(be);
    }

    @LuaFunction(mainThread = true)
    public static void setGlowing(BlackboardBlockTile be, boolean glowing) {
        be.setGlowing(glowing);
        Lua.sync(be);
    }

    // ---- Way signs and doormats ----

    private static List<Object> lines(TextHolder text) {
        List<Object> out = new ArrayList<>();
        for (int i = 0; i < text.size(); i++) out.add(text.getMessage(i, false).getString());
        return out;
    }

    private static void write(TextHolder text, int line, String message) throws LuaException {
        Lua.between(line, 1, text.size(), "Line");
        if (message.length() > 100) throw new LuaException("Text is too long");
        text.setMessage(line - 1, Component.literal(message));
    }

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getSigns(SignPostBlockTile be) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (boolean up : new boolean[]{true, false}) {
            var sign = be.getSign(up);
            if (sign.active()) out.put(up ? "top" : "bottom", Lua.map("text", lines(sign.text).getFirst(), "yaw", sign.yaw(), "left", sign.left()));
        }
        return out;
    }

    private static SignPostBlockTile.Sign sign(SignPostBlockTile be, String which) throws LuaException {
        if (!which.equals("top") && !which.equals("bottom")) throw new LuaException("Expected 'top' or 'bottom'");
        var sign = be.getSign(which.equals("top"));
        if (!sign.active()) throw new LuaException("There is no " + which + " sign on this post");
        return sign;
    }

    @LuaFunction(mainThread = true)
    public static void setSignText(SignPostBlockTile be, String which, String message) throws LuaException {
        write(sign(be, which).text, 1, message);
        Lua.sync(be);
    }

    @LuaFunction(mainThread = true)
    public static void pointSignAt(SignPostBlockTile be, String which, int x, int z) throws LuaException {
        sign(be, which).pointToward(be.getBlockPos(), new BlockPos(x, be.getBlockPos().getY(), z));
        Lua.sync(be);
    }

    @LuaFunction(mainThread = true)
    public static List<Object> getText(DoormatBlockTile be) {
        return lines(be.getTextHolder(0));
    }

    @LuaFunction(mainThread = true)
    public static void setText(DoormatBlockTile be, int line, String message) throws LuaException {
        write(be.getTextHolder(0), line, message);
        Lua.sync(be);
    }

    // ---- Small mechanisms ----

    @LuaFunction(mainThread = true)
    public static boolean isOpen(FaucetBlockTile be) {
        return be.isOpen();
    }

    @LuaFunction(mainThread = true)
    public static void setOpen(FaucetBlockTile be, boolean open) {
        if (be.isOpen() != open) Lua.setState(be, FaucetBlock.ENABLED, !be.getBlockState().getValue(FaucetBlock.ENABLED));
    }

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getStatus(JarBlockTile be) {
        Map<String, Object> m = Lua.status(be);
        var tank = be.getSoftFluidTank();
        m.put("fluid", tank.isEmpty() ? null : Lua.toLua(tank.getFluid().getHolder()));
        m.put("amount", tank.getFluidCount());
        m.put("capacity", tank.getCapacity());
        return m;
    }

    /** One step of rope: down winds out, up winds in. */
    @LuaFunction(mainThread = true)
    public static void wind(PulleyBlockTile be, boolean down) {
        be.windByCrank(down);
    }

    @LuaFunction(mainThread = true)
    public static void setReversed(TurnTableBlockTile be, boolean reversed) {
        Lua.setState(be, TurnTableBlock.INVERTED, reversed);
    }

    @LuaFunction(value = "getStatus", mainThread = true)
    public static Map<String, Object> getHourglass(HourGlassBlockTile be) {
        Map<String, Object> m = Lua.status(be);
        m.put("progress", be.getProgress(1));
        m.put("signal", be.getPower());
        return m;
    }
}
