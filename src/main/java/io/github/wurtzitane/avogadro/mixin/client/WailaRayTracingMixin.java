package io.github.wurtzitane.avogadro.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import io.github.wurtzitane.avogadro.Config;
import io.github.wurtzitane.avogadro.client.WorldHudController;

import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "mcp.mobius.waila.overlay.RayTracing", remap = false)
public abstract class WailaRayTracingMixin {

    @WrapOperation(method = "rayTrace", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;rayTraceBlocks(Lnet/minecraft/util/math/Vec3d;Lnet/minecraft/util/math/Vec3d;Z)Lnet/minecraft/util/math/RayTraceResult;", remap = true))
    private RayTraceResult avogadro$fluidTarget(World world, Vec3d start, Vec3d end, boolean liquids,
            Operation<RayTraceResult> original) {
        RayTraceResult hit = original.call(world, start, end, liquids);
        return WorldHudController.targetWithFluid(world, start, end, hit, Config.HudProvider.WAILA);
    }
}
