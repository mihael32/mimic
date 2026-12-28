package mimic;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

public class MimicClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(MimicMod.MIMIC, Renderer::new);
    }

    static class Renderer extends HumanoidMobRenderer<MimicEntity, PlayerModel<MimicEntity>> {
        private static final ResourceLocation SHADOW = new ResourceLocation("mimic", "textures/entity/shadow.png");
        private final PlayerModel<MimicEntity> wide, slim;

        Renderer(EntityRendererProvider.Context c) {
            super(c, new PlayerModel<>(c.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
            wide = model;
            slim = new PlayerModel<>(c.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        }

        private static PlayerInfo info(MimicEntity e) {
            var connection = Minecraft.getInstance().getConnection();
            if (!e.isDisguised() || e.getTargetPlayer() == null || connection == null) return null;
            return connection.getPlayerInfo(e.getTargetPlayer());
        }

        @Override
        public void render(MimicEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            PlayerInfo i = info(e);
            model = i != null && "slim".equals(i.getModelName()) ? slim : wide;
            super.render(e, yaw, partial, pose, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(MimicEntity e) {
            if (!e.isDisguised()) return SHADOW;
            PlayerInfo i = info(e);
            return i != null ? i.getSkinLocation() : DefaultPlayerSkin.getDefaultSkin(e.getUUID());
        }
    }
}
