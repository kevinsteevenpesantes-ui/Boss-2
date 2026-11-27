package com.example.bossmod;

import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.ZombieEntityModel;
import net.minecraft.client.render.entity.state.ZombieEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

/**
 * Usa el modelo del zombi (x2 de tamano) con textura propia.
 * Para un modelo 100% custom con animaciones de Blockbench, ver el README (GeckoLib).
 */
public class BossRenderer extends BipedEntityRenderer<BossEntity, BossRenderer.BossRenderState, ZombieEntityModel<BossRenderer.BossRenderState>> {
	/** Estado de render con la bandera de furia (se rellena en updateRenderState). */
	public static class BossRenderState extends ZombieEntityRenderState {
		public boolean enraged;
	}

	private static final Identifier TEXTURE = Identifier.of(BossMod.MOD_ID, "textures/entity/boss.png");

	public BossRenderer(EntityRendererFactory.Context ctx) {
		super(ctx, new ZombieEntityModel<>(ctx.getPart(EntityModelLayers.ZOMBIE)), 1.0f);
	}

	@Override
	public BossRenderState createRenderState() {
		return new BossRenderState();
	}

	@Override
	public Identifier getTexture(BossRenderState state) {
		return TEXTURE;
	}

	@Override
	public void updateRenderState(BossEntity entity, BossRenderState state, float tickDelta) {
		super.updateRenderState(entity, state, tickDelta);
		// Brazos arriba mientras prepara o ejecuta un ataque
		state.attacking = entity.isRaised();
		state.enraged = entity.isEnraged();
	}

	@Override
	protected void scale(BossRenderState state, MatrixStack matrices) {
		float s = 2.0f;
		if (state.attacking) s *= 1.04f; // se "infla" al preparar un ataque
		if (state.enraged) {
			// furia: late rapido y tiembla
			s *= 1.0f + 0.05f * MathHelper.sin(state.age * 1.1f);
			matrices.translate(MathHelper.sin(state.age * 2.7f) * 0.03f, 0.0f, 0.0f);
		}
		matrices.scale(s, s, s);
	}
}
