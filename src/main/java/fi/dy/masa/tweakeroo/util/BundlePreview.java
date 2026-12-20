package fi.dy.masa.tweakeroo.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.MathHelper;

/** The 1.20.4 bundle stores its stacks in ordered Items NBT, not a data component. */
public final class BundlePreview {
    private BundlePreview() {}

    public static boolean bundleHasItems(ItemStack stack) {
        return stack.isOf(Items.BUNDLE) && stack.hasNbt()
                && !stack.getNbt().getList("Items", NbtElement.COMPOUND_TYPE).isEmpty();
    }

    public static void renderBundlePreview(ItemStack stack, int x, int y, int columns, boolean colored, DrawContext draw) {
        if (!bundleHasItems(stack)) return;
        drawContents(stack.getNbt().getList("Items", NbtElement.COMPOUND_TYPE), x, y,
                MathHelper.clamp(columns,6,9), false, colored, draw);
    }

    public static void renderNbtItemsPreview(ItemStack stack, NbtCompound tag, int x, int y, boolean colored, DrawContext draw) {
        drawContents(tag.getList("EnderItems", NbtElement.COMPOUND_TYPE), x, y, 9, true, colored, draw);
    }

    private static void drawContents(NbtList items, int baseX, int baseY, int columns,
                                     boolean ender, boolean tint, DrawContext context) {
        if (items.isEmpty()) return;
        int slots = ender ? 27 : Math.min(64, items.size());
        int rows = (slots+columns-1)/columns, width = 12+columns*18, height = 12+rows*18;
        float scale = Math.min(1F, Math.min(context.getScaledWindowWidth()/(float)width,
                context.getScaledWindowHeight()/(float)height));
        int x = MathHelper.clamp(baseX+8,0,Math.max(0,context.getScaledWindowWidth()-(int)(scale*width)));
        int y = MathHelper.clamp(baseY-18-(int)(height*scale),0,Math.max(0,context.getScaledWindowHeight()-(int)(height*scale)));
        var matrices = context.getMatrices();
        matrices.push();
        try {
            matrices.translate(x,y,500);
            matrices.scale(scale,scale,1);
            context.fill(0,0,width,height,0xff1b1720);
            context.fill(1,1,width-1,height-1,tint ? 0xffbd906d : 0xffc6c6c6);
            for (int i = 0; i < rows*columns; i++) {
                int sx=6+(i%columns)*18, sy=6+(i/columns)*18;
                context.fill(sx,sy,sx+18,sy+18,0xffeeeeee);
                context.fill(sx,sy,sx+17,sy+17,0xff474747);
                context.fill(sx+1,sy+1,sx+17,sy+17,tint ? 0xff82654d : 0xff8b8b8b);
            }
            for (int i=0; i<Math.min(slots,items.size()); i++) {
                NbtCompound tag = items.getCompound(i);
                int slot = ender ? tag.getByte("Slot") & 255 : i;
                if (slot>=slots) continue;
                ItemStack item = ItemStack.fromNbt(tag);
                if (item.isEmpty()) continue;
                int sx=7+(slot%columns)*18, sy=7+(slot/columns)*18;
                context.drawItem(item,sx,sy);
                context.drawItemInSlot(MinecraftClient.getInstance().textRenderer,item,sx,sy);
            }
        } finally { matrices.pop(); }
    }
}
