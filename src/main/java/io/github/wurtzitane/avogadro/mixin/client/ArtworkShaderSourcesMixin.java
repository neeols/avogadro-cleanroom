package io.github.wurtzitane.avogadro.mixin.client;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import io.github.wurtzitane.avogadro.client.ArtworkShaderSources;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds draw-scoped flat-artwork corrections after the optional shader loader has expanded and transformed a pack. */
@Pseudo
@Mixin(targets = "net.coderbot.iris.pipeline.transform.TransformPatcher", remap = false)
public abstract class ArtworkShaderSourcesMixin {
    /**
     * Runs outside the inner transform, after providers such as Pulsar have completed their return injections. Sharing
     * their cancellable return point would skip one provider's changes. Cached maps are copied, never edited.
     */
    @Inject(method = "patchAttributes(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lnet/coderbot/iris/gbuffer_overrides/matching/InputAvailability;)Ljava/util/Map;", at = @At("RETURN"), cancellable = true, remap = false)
    private static void avogadro$artwork(String vertex, String geometry, String control, String evaluation,
            String fragment, @Coerce Object parameters, CallbackInfoReturnable<Map<?, String>> callback) {
        Map<?, String> original = callback.getReturnValue();
        if (original == null)
            return;
        Object vertexKey = original.keySet().stream()
                .filter(key -> key instanceof Enum<?> type && type.name().equals("VERTEX")).findFirst().orElse(null);
        Map<Object, String> changed = null;
        for (var entry : original.entrySet()) {
            if (!(entry.getKey() instanceof Enum<?> type) || !type.name().equals("FRAGMENT"))
                continue;
            String patched = ArtworkShaderSources.fragment(entry.getValue());
            if (java.util.Objects.equals(patched, entry.getValue()))
                continue;
            String vertexSource = vertexKey == null ? null : original.get(vertexKey);
            String planar = geometry == null && control == null && evaluation == null
                    ? ArtworkShaderSources.vertex(vertexSource)
                    : vertexSource;
            boolean plane = !java.util.Objects.equals(planar, vertexSource);
            if (plane)
                patched = ArtworkShaderSources.fragment(entry.getValue(), true);
            if (changed == null) {
                changed = new LinkedHashMap<>();
                original.forEach(changed::put);
            }
            changed.put(entry.getKey(), patched);
            if (plane)
                changed.put(vertexKey, planar);
        }
        if (changed != null)
            callback.setReturnValue(Collections.unmodifiableMap(changed));
    }
}
