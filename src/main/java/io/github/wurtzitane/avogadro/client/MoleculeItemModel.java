package io.github.wurtzitane.avogadro.client;

import java.util.List;

import javax.annotation.Nullable;
import javax.vecmath.Matrix4f;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.EnumFacing;

import org.apache.commons.lang3.tuple.Pair;

/** Preserves native item geometry while identifying dropped-item draws for their pitch preference. */
final class MoleculeItemModel implements IBakedModel {
    private final IBakedModel delegate;
    /** Wraps the native builtin model without changing its authored transforms. */
    MoleculeItemModel(IBakedModel delegate) {
        this.delegate = delegate;
    }

    /** {@inheritDoc} */
    @Override
    public Pair<? extends IBakedModel, Matrix4f> handlePerspective(ItemCameraTransforms.TransformType type) {
        var transformed = delegate.handlePerspective(type);
        MoleculeItemRenderer.perspective(type == ItemCameraTransforms.TransformType.GROUND);
        return Pair.of(this, transformed.getRight());
    }

    /** {@inheritDoc} */
    @Override
    public List<BakedQuad> getQuads(@Nullable IBlockState state, @Nullable EnumFacing side, long random) {
        return delegate.getQuads(state, side, random);
    }

    /** {@inheritDoc} */
    @Override
    public boolean isAmbientOcclusion() {
        return delegate.isAmbientOcclusion();
    }

    /** {@inheritDoc} */
    @Override
    public boolean isGui3d() {
        return delegate.isGui3d();
    }

    /** {@inheritDoc} */
    @Override
    public boolean isBuiltInRenderer() {
        return delegate.isBuiltInRenderer();
    }

    /** {@inheritDoc} */
    @Override
    public TextureAtlasSprite getParticleTexture() {
        return delegate.getParticleTexture();
    }

    /** {@inheritDoc} */
    @Override
    public ItemCameraTransforms getItemCameraTransforms() {
        return delegate.getItemCameraTransforms();
    }

    /** {@inheritDoc} */
    @Override
    public ItemOverrideList getOverrides() {
        return delegate.getOverrides();
    }
}
