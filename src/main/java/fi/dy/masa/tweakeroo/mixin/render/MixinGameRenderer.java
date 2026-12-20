package fi.dy.masa.tweakeroo.mixin.render;

import java.util.function.Predicate;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.AbstractDecorationEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import fi.dy.masa.tweakeroo.config.Callbacks;
import fi.dy.masa.tweakeroo.config.Configs;
import fi.dy.masa.tweakeroo.config.FeatureToggle;
import fi.dy.masa.tweakeroo.config.Hotkeys;
import fi.dy.masa.tweakeroo.util.CameraUtils;
import fi.dy.masa.tweakeroo.util.MiscUtils;

@Mixin(value = GameRenderer.class, priority = 1001)
public abstract class MixinGameRenderer
{
    @Shadow @Final private MinecraftClient client;

    @Unique private float realYaw;
    @Unique private float realPitch;

    @Inject(method = "renderWorld", at = @At("HEAD"), cancellable = true)
    private void tweakeroo_onRenderWorld(CallbackInfo ci)
    {
        if (Callbacks.skipWorldRendering)
        {
            ci.cancel();
        }
    }

    @Inject(method = "getFov", at = @At("HEAD"), cancellable = true)
    private void tweakeroo_applyZoom(Camera camera, float tickDelta, boolean changingFov, CallbackInfoReturnable<Double> cir)
    {
        if (MiscUtils.isZoomActive())
        {
            cir.setReturnValue(Configs.Generic.ZOOM_FOV.getDoubleValue());
        }
    }

    @ModifyArg(method = "updateTargetedEntity",
               at = @At(value = "INVOKE",
                        target = "Lnet/minecraft/entity/projectile/ProjectileUtil;raycast(" +
                                 "Lnet/minecraft/entity/Entity;" +
                                 "Lnet/minecraft/util/math/Vec3d;" +
                                 "Lnet/minecraft/util/math/Vec3d;" +
                                 "Lnet/minecraft/util/math/Box;" +
                                 "Ljava/util/function/Predicate;D)" +
                                 "Lnet/minecraft/util/hit/EntityHitResult;"))
    private Predicate<Entity> tweakeroo_overrideTargetedEntityCheck(Predicate<Entity> predicate)
    {
        if (Configs.Disable.DISABLE_DEAD_MOB_TARGETING.getBooleanValue())
        {
            predicate = predicate.and((entityIn) -> (entityIn instanceof LivingEntity) == false || ((LivingEntity) entityIn).getHealth() > 0f);
        }

        if ((FeatureToggle.TWEAK_HANGABLE_ENTITY_BYPASS.getBooleanValue() && this.client.player != null
             && this.client.player.isSneaking() == Configs.Generic.HANGABLE_ENTITY_BYPASS_INVERSE.getBooleanValue()))
        {
            predicate = predicate.and((entityIn) -> (entityIn instanceof AbstractDecorationEntity) == false);
        }

        return predicate;
    }

    @Inject(method = "renderWorld", at = @At(
                value = "INVOKE", shift = Shift.AFTER,
                target = "Lnet/minecraft/client/render/GameRenderer;updateTargetedEntity(F)V"))
    private void tweakeroo_overrideRenderViewEntityPre(CallbackInfo ci)
    {
        if (FeatureToggle.TWEAK_ELYTRA_CAMERA.getBooleanValue() && Hotkeys.ELYTRA_CAMERA.getKeybind().isKeybindHeld())
        {
            Entity entity = this.client.getCameraEntity();

            if (entity != null)
            {
                this.realYaw = entity.getYaw();
                this.realPitch = entity.getPitch();
                MiscUtils.setEntityRotations(entity, CameraUtils.getCameraYaw(), CameraUtils.getCameraPitch());
            }
        }
    }

    @Inject(method = "renderWorld", at = @At("RETURN"))
    private void tweakeroo_overrideRenderViewEntityPost(CallbackInfo ci)
    {
        if (FeatureToggle.TWEAK_ELYTRA_CAMERA.getBooleanValue() && Hotkeys.ELYTRA_CAMERA.getKeybind().isKeybindHeld())
        {
            Entity entity = this.client.getCameraEntity();

            if (entity != null)
            {
                MiscUtils.setEntityRotations(entity, this.realYaw, this.realPitch);
            }
        }
    }

    // 1.20.4 has a single shared reach and a separate hardcoded 3-block combat limit.
    // Recompute the entity hit independently, but never target through a blocking surface.
    @Inject(method="updateTargetedEntity",at=@At("RETURN"))
    private void tweakeroo_finishTargeting(float tickDelta, CallbackInfo ci) {
        tweakeroo_overrideEntityReachDistance(tickDelta);
        if (client.player == null || client.world == null || client.interactionManager == null ||
                !FeatureToggle.TWEAK_SELECTIVE_BLOCKS_RENDERING.getBooleanValue() ||
                Configs.Generic.SELECTIVE_BLOCKS_NO_HIT.getBooleanValue()) return;
        Entity view = client.getCameraEntity();
        if (FeatureToggle.TWEAK_FREE_CAMERA.getBooleanValue() && Configs.Generic.FREE_CAMERA_PLAYER_INPUTS.getBooleanValue()
                && !FeatureToggle.TWEAK_AREA_SELECTOR.getBooleanValue()) view = client.player;
        if (view==null) return;
        var origin=view.getCameraPosVec(tickDelta);
        var end=origin.add(view.getRotationVec(tickDelta).multiply(client.interactionManager.getReachDistance()));
        var hidden=fi.dy.masa.tweakeroo.tweaks.RenderTweaks.getFakeWorld();
        if (hidden==null) return;
        var hit=hidden.raycast(new net.minecraft.world.RaycastContext(origin,end,net.minecraft.world.RaycastContext.ShapeType.OUTLINE,
                net.minecraft.world.RaycastContext.FluidHandling.NONE,view));
        if (hit.getType()!=net.minecraft.util.hit.HitResult.Type.BLOCK ||
                fi.dy.masa.tweakeroo.tweaks.RenderTweaks.isPositionValidForRendering(hit.getBlockPos())) return;
        if (client.crosshairTarget==null || client.crosshairTarget.getType()==net.minecraft.util.hit.HitResult.Type.MISS
                || origin.squaredDistanceTo(hit.getPos()) < origin.squaredDistanceTo(client.crosshairTarget.getPos())) {
            client.crosshairTarget=hit;
            client.targetedEntity=null;
        }
    }

    @Unique
    private void tweakeroo_overrideEntityReachDistance(float tickDelta) {
        if (!FeatureToggle.TWEAK_ENTITY_REACH_OVERRIDE.getBooleanValue() ||
            client.player == null || client.world == null || client.interactionManager == null) return;
        Entity view = client.getCameraEntity();
        if (FeatureToggle.TWEAK_FREE_CAMERA.getBooleanValue() && Configs.Generic.FREE_CAMERA_PLAYER_INPUTS.getBooleanValue()
                && !FeatureToggle.TWEAK_AREA_SELECTOR.getBooleanValue()) view = client.player;
        if (view == null) return;
        double reach = Configs.Generic.ENTITY_REACH_DISTANCE.getDoubleValue();
        if (!client.isIntegratedServerRunning()) reach = Math.min(reach, client.interactionManager.hasExtendedReach() ? 7.0 : 4.0);
        var start = view.getCameraPosVec(tickDelta);
        var step = view.getRotationVec(tickDelta).multiply(reach);
        var block = view.raycast(client.interactionManager.getReachDistance(),tickDelta,false);
        var barrier = view.raycast(reach,tickDelta,false);
        double limit = barrier.getType() == net.minecraft.util.hit.HitResult.Type.MISS ? reach*reach : start.squaredDistanceTo(barrier.getPos());
        var probe = net.minecraft.entity.projectile.ProjectileUtil.raycast(view,start,start.add(step),
            view.getBoundingBox().stretch(step).expand(1.0),
            tweakeroo_overrideTargetedEntityCheck(e -> !e.isSpectator() && e.canHit()),limit);
        client.crosshairTarget = probe != null ? probe : block;
        client.targetedEntity = probe == null ? null : probe.getEntity();
    }
}
