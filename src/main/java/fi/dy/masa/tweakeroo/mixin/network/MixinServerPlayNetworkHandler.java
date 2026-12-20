package fi.dy.masa.tweakeroo.mixin.network;

import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import fi.dy.masa.tweakeroo.config.Configs;

@Mixin(value = ServerPlayNetworkHandler.class, priority = 1005)
public class MixinServerPlayNetworkHandler
{
    // On 1.20.4 local 9 is the hit offset, immediately after Vec3d.subtract.
    // Preserve Litematica's result when this mod's option is off.
    @ModifyVariable(method = "onPlayerInteractBlock", at = @At("STORE"), index = 9, require = 1, allow = 1)
    private Vec3d tweakeroo_removeHitPosCheck(Vec3d offset)
    {
        return Configs.Generic.ITEM_USE_PACKET_CHECK_BYPASS.getBooleanValue() ? Vec3d.ZERO : offset;
    }
}
