package fi.dy.masa.tweakeroo.renderer;

import javax.annotation.Nullable;
import org.apache.commons.lang3.tuple.Pair;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.EnderChestBlockEntity;
import net.minecraft.block.entity.CrafterBlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.PiglinEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.EnderChestInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.DyeColor;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.profiler.Profiler;
import net.minecraft.world.World;
import fi.dy.masa.malilib.render.InventoryOverlay;
import fi.dy.masa.malilib.render.InventoryOverlay.InventoryRenderType;
import fi.dy.masa.malilib.util.InventoryUtils;
import fi.dy.masa.malilib.util.WorldUtils;
import fi.dy.masa.tweakeroo.Reference;
import fi.dy.masa.tweakeroo.config.Configs;
import fi.dy.masa.tweakeroo.data.EntityDataManager;
import fi.dy.masa.tweakeroo.mixin.entity.IMixinAbstractHorseEntity;
import fi.dy.masa.tweakeroo.util.RayTraceUtils;

/**
 * Inventory inspection for MaLiLib 0.18.x. Hold the preview binding for a HUD,
 * then use the screen binding to pin the target and inspect individual stacks.
 * No inventory clicks are forwarded to the server.
 */
public class InventoryOverlayHandler {
    private static final InventoryOverlayHandler INSTANCE = new InventoryOverlayHandler();
    public static InventoryOverlayHandler getInstance() { return INSTANCE; }

    public record Context(World world, @Nullable BlockPos pos, @Nullable Entity entity,
                          @Nullable Inventory inv, @Nullable BlockEntity be, NbtCompound nbt) {}
    private Context context;
    public String getModId() { return Reference.MOD_ID; }
    public EntityDataManager getDataSyncer() { return EntityDataManager.getInstance(); }
    public boolean isEmpty() { return context == null; }
    public void reset() { context = null; }
    public @Nullable Context getRenderContextNullable() { return context; }

    public @Nullable Context getRenderContext(DrawContext draw, Profiler profiler, MinecraftClient mc) {
        if (mc.currentScreen instanceof InventoryOverlayScreen) return context;
        profiler.push("tweakeroo_inventory_overlay");
        try {
            Context target = getTargetInventory(mc);
            if (target != null) renderInventoryOverlay(target, draw, mc,
                    Configs.Generic.SHULKER_DISPLAY_BACKGROUND_COLOR.getBooleanValue(),
                    Configs.Generic.INVENTORY_PREVIEW_VILLAGER_BG_COLOR.getBooleanValue());
            return target;
        } finally {
            profiler.pop();
        }
    }

    public void renderInventoryOverlay(Context target, DrawContext draw, MinecraftClient mc, boolean shulkerColor, boolean villagerColor) {
        new Painter(draw, mc, -1, -1).paint(target, shulkerColor, villagerColor);
    }

    public void refreshInventoryOverlay(MinecraftClient mc, boolean shulkerColor) {
        Context current = getTargetInventory(mc);
        if (current != null) mc.setScreen(new InventoryOverlayScreen(current, shulkerColor));
    }

    public @Nullable Context getTargetInventory(MinecraftClient mc) {
        context = null;
        World world = WorldUtils.getBestWorld(mc);
        Entity camera = mc.getCameraEntity();
        if (world == null || mc.world == null || mc.player == null || camera == null || mc.interactionManager == null) return null;
        HitResult hit = camera == mc.player ? mc.crosshairTarget : RayTraceUtils.getRayTraceFromEntity(mc.world,camera,false);
        if (hit == null || hit.getType() == HitResult.Type.MISS) return null;
        if (hit instanceof BlockHitResult block) {
            context = inspectBlock(world, block.getBlockPos());
        } else if (hit instanceof EntityHitResult target && !target.getEntity().getUuid().equals(camera.getUuid())) {
            context = inspectEntity(world, target.getEntity());
        }
        return context;
    }

    private @Nullable Context inspectBlock(World world, BlockPos pos) {
        if (!world.isChunkLoaded(pos)) return null;
        var state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof BlockEntityProvider)) return null;
        BlockEntity be = world.getBlockEntity(pos);
        NbtCompound data = new NbtCompound();
        if (!(world instanceof ServerWorld)) {
            Pair<BlockEntity,NbtCompound> pair = getDataSyncer().requestBlockEntity(world,pos);
            if (pair != null) {
                if (pair.getLeft() != null) be = pair.getLeft();
                if (pair.getRight() != null) data = pair.getRight();
            }
            if (state.getBlock() instanceof ChestBlock && state.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE) {
                BlockPos other = pos.offset(ChestBlock.getFacing(state));
                if (world.isChunkLoaded(other)) getDataSyncer().requestBlockEntity(world, other);
            }
        }
        return getTargetInventoryFromBlock(world, pos, be, data);
    }

    public @Nullable Context getTargetInventoryFromBlock(World world, BlockPos pos, @Nullable BlockEntity be, NbtCompound data) {
        if (world == null || !world.isChunkLoaded(pos)) return null;
        Inventory inv = world instanceof ServerWorld ? InventoryUtils.getInventory(world, pos) : getDataSyncer().getBlockInventory(world,pos,false);
        if (be instanceof EnderChestBlockEntity || "minecraft:ender_chest".equals(data.getString("id"))) {
            var local = MinecraftClient.getInstance().player;
            PlayerEntity player = local == null ? null : world.getPlayerByUuid(local.getUuid());
            if (player == null) return null;
            var pair = getDataSyncer().requestEntity(world, player.getId());
            inv = ender(player, pair == null ? null : pair.getRight());
        }
        if (inv == null) inv = EntityDataManager.inventoryFromNbt(data, be instanceof Inventory base ? base.size() : -1,null);
        return inv == null ? null : new Context(world,pos.toImmutable(),null,inv,be,data);
    }

    private @Nullable Context inspectEntity(World world, Entity previous) {
        Entity entity = world.getEntityById(previous.getId());
        if (entity == null || entity.isRemoved() || !entity.getUuid().equals(previous.getUuid())) return null;
        var pair = getDataSyncer().requestEntity(world,entity.getId());
        NbtCompound data = pair != null && pair.getRight() != null ? pair.getRight() : new NbtCompound();
        return getTargetInventoryFromEntity(entity, data);
    }

    public @Nullable Context getTargetInventoryFromEntity(Entity entity, NbtCompound data) {
        if (entity == null) return null;
        Inventory inv = null;
        if (entity instanceof Inventory inventory) inv = inventory;
        else if (entity instanceof PlayerEntity player) inv = new SimpleInventory(player.getInventory().main.toArray(new ItemStack[0]));
        else if (entity instanceof VillagerEntity villager) inv = villager.getInventory();
        else if (entity instanceof AbstractHorseEntity horse) inv = ((IMixinAbstractHorseEntity)horse).tweakeroo_getHorseInventory();
        else if (entity instanceof PiglinEntity piglin) inv = piglin.getInventory();
        if (!data.isEmpty() && (inv == null || inv.isEmpty() || entity.getWorld().isClient)) {
            Inventory synced = EntityDataManager.inventoryFromNbt(data,inv == null ? -1 : inv.size(),entity);
            if (synced != null && (inv == null || inv.isEmpty() || !synced.isEmpty())) inv = synced;
        }
        if (inv == null && !(entity instanceof LivingEntity)) return null;
        return new Context(entity.getWorld(),null,entity,inv,null,data);
    }

    private static EnderChestInventory ender(PlayerEntity player, @Nullable NbtCompound data) {
        if (data == null || !data.contains("EnderItems",NbtElement.LIST_TYPE)) return player.getEnderChestInventory();
        EnderChestInventory result = new EnderChestInventory();
        result.readNbtList(data.getList("EnderItems",NbtElement.COMPOUND_TYPE));
        return result;
    }

    public static final class InventoryOverlayScreen extends Screen {
        private Context preview;
        private final boolean shulkerColor;
        private int frames;
        public InventoryOverlayScreen(Context preview, boolean shulkerColor) {
            super(Text.translatable("tweakeroo.config.hotkey.name.inventoryPreviewToggleScreen"));
            this.preview = preview;
            this.shulkerColor = shulkerColor;
        }
        @Override public boolean shouldPause() { return false; }
        @Override public void render(DrawContext draw, int mouseX, int mouseY, float delta) {
            if (client == null || client.world == null || WorldUtils.getBestWorld(client) != preview.world()) {
                close();
                return;
            }
            if (++frames % 4 == 0) {
                Context updated = preview.pos() == null ? INSTANCE.inspectEntity(preview.world(),preview.entity()) :
                        INSTANCE.inspectBlock(preview.world(),preview.pos());
                if (updated == null) {
                    close();
                    return;
                }
                preview = updated;
                INSTANCE.context = updated;
            }
            new Painter(draw,client,mouseX,mouseY).paint(preview,shulkerColor,
                    Configs.Generic.INVENTORY_PREVIEW_VILLAGER_BG_COLOR.getBooleanValue());
        }
    }

    private static final class Painter {
        final DrawContext draw;
        final MinecraftClient mc;
        final int xMouse, yMouse;
        ItemStack tooltip = ItemStack.EMPTY;
        private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};

        Painter(DrawContext draw,MinecraftClient mc,int xMouse,int yMouse) {
            this.draw=draw; this.mc=mc; this.xMouse=xMouse; this.yMouse=yMouse;
        }

        void paint(Context c, boolean shulkerColor, boolean villagerColor) {
            int cx = draw.getScaledWindowWidth()/2, cy = draw.getScaledWindowHeight()/2;
            LivingEntity living = c.entity() instanceof LivingEntity target ? target : null;
            Inventory inv = c.inv();
            int equipmentX = cx-55, equipmentY = Math.max(2,cy-92);
            if (inv != null && inv.size()>0) {
                InventoryRenderType type = chooseType(c,inv);
                boolean horse = living instanceof AbstractHorseEntity && inv.size() >= 2;
                int first = horse ? 2 : 0;
                int count = inv.size()-first;
                var props = InventoryOverlay.getInventoryPropsTemp(type,count);
                int x = living == null ? cx-props.width/2 : cx+2;
                x = Math.max(3,Math.min(x,draw.getScaledWindowWidth()-props.width-3));
                if (living != null) equipmentX = Math.max(3,x-57);
                int y = Math.max(3,Math.min(cy-props.height-6, living == null ? cy : cy-92));
                int columns = props.slotsPerRow;
                if (horse) {
                    show(type,inv,x,y,1,0,2,null);
                    x += 36;
                }
                if (count>0) {
                    ShulkerBoxBlock box = c.be()!=null && c.be().getCachedState().getBlock() instanceof ShulkerBoxBlock b ? b : null;
                    fi.dy.masa.malilib.render.RenderUtils.setShulkerboxBackgroundTintColor(box,shulkerColor);
                    show(type,inv,x,y,columns,first,count,c);
                }
            }
            if (living instanceof PlayerEntity player) {
                int x = Math.max(3,Math.min(cx+2,draw.getScaledWindowWidth()-180));
                show(InventoryRenderType.GENERIC,ender(player,c.nbt()),x,cy+6,9,0,27,null);
            } else if (living instanceof MerchantEntity) {
                NbtList offers = c.nbt().getCompound("Offers").getList("Recipes",NbtElement.COMPOUND_TYPE);
                int size = Math.min(18,offers.size());
                if (size>0) {
                    SimpleInventory selling = new SimpleInventory(size<=9 ? 9 : 18);
                    for(int i=0;i<size;i++) selling.setStack(i,ItemStack.fromNbt(offers.getCompound(i).getCompound("sell")));
                    if(villagerColor && living instanceof VillagerEntity v) {
                        float[] tint = professionColor(Registries.VILLAGER_PROFESSION.getId(v.getVillagerData().getProfession()).getPath()).getColorComponents();
                        fi.dy.masa.malilib.render.RenderUtils.color(tint[0],tint[1],tint[2],1f);
                    }
                    show(InventoryRenderType.GENERIC,selling,Math.max(3,cx-88),cy+6,9,0,selling.size(),null);
                }
            }
            if (living != null) {
                InventoryOverlay.renderEquipmentOverlayBackground(equipmentX,equipmentY,living,draw);
                InventoryOverlay.renderEquipmentStacks(living,equipmentX,equipmentY,mc,draw);
                for(int i=0;i<ARMOR.length;i++) hover(living.getEquippedStack(ARMOR[i]),equipmentX+8,equipmentY+8+18*i);
                hover(living.getMainHandStack(),equipmentX+29,equipmentY+44);
                hover(living.getOffHandStack(),equipmentX+29,equipmentY+62);
            }
            if (!tooltip.isEmpty()) draw.drawItemTooltip(mc.textRenderer,tooltip,xMouse,yMouse);
        }

        private static InventoryRenderType chooseType(Context c, Inventory inv) {
            if (c.entity() instanceof VillagerEntity || c.entity() instanceof PiglinEntity) return InventoryRenderType.VILLAGER;
            if (c.entity() instanceof AbstractHorseEntity) return InventoryRenderType.HORSE;
            if (c.be() instanceof CrafterBlockEntity) return InventoryRenderType.DISPENSER;
            if (inv instanceof SimpleInventory) return InventoryRenderType.GENERIC;
            return InventoryOverlay.getInventoryType(inv);
        }

        private void show(InventoryRenderType type, Inventory inv, int x, int y, int columns, int start, int count, @Nullable Context c) {
            var props = InventoryOverlay.getInventoryPropsTemp(type,count);
            InventoryOverlay.renderInventoryBackground(type,x,y,columns,count,mc);
            fi.dy.masa.malilib.render.RenderUtils.color(1f,1f,1f,1f);
            int left=x+props.slotOffsetX,top=y+props.slotOffsetY;
            InventoryOverlay.renderInventoryStacks(type,inv,left,top,columns,start,count,mc,draw);
            for (int i=0;i<count;i++) {
                int xx=left+18*(i%columns), yy=top+18*(i/columns);
                if (type==InventoryRenderType.FURNACE) {
                    xx=left+(i==2?68:8); yy=top+(i==2?26:8+i*36);
                } else if (type==InventoryRenderType.BREWING_STAND) {
                    xx=left+new int[]{47,70,93,70,8}[i]; yy=top+new int[]{42,49,42,8,8}[i];
                }
                if (c!=null && c.be() instanceof CrafterBlockEntity crafter && crafter.isSlotDisabled(i)) {
                    draw.fill(xx,yy,xx+16,yy+16,0xb0444444);
                }
                hover(inv.getStack(i+start),xx,yy);
            }
        }

        private void hover(ItemStack stack,int x,int y) {
            if (xMouse>=x && xMouse<x+16 && yMouse>=y && yMouse<y+16) tooltip=stack;
        }

        private static DyeColor professionColor(String key) {
            return switch(key) {
                case "none" -> DyeColor.BLUE;
                case "armorer" -> DyeColor.GRAY;
                case "butcher" -> DyeColor.PINK;
                case "cartographer" -> DyeColor.LIGHT_BLUE;
                case "cleric" -> DyeColor.PURPLE;
                case "farmer" -> DyeColor.YELLOW;
                case "fisherman" -> DyeColor.CYAN;
                case "fletcher" -> DyeColor.ORANGE;
                case "leatherworker" -> DyeColor.BROWN;
                case "librarian" -> DyeColor.RED;
                case "mason" -> DyeColor.MAGENTA;
                case "nitwit" -> DyeColor.GREEN;
                case "shepherd" -> DyeColor.WHITE;
                case "toolsmith" -> DyeColor.LIGHT_GRAY;
                case "weaponsmith" -> DyeColor.BLACK;
                default -> DyeColor.LIME;
            };
        }
    }
}
