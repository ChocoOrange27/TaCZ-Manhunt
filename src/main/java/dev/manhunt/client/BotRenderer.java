package dev.manhunt.client;

import dev.manhunt.HuntBot;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

final class BotRenderer extends HumanoidMobRenderer<HuntBot, PlayerModel<HuntBot>> {
    private static final ResourceLocation RUNNER = texture("runner"), HUNTER = texture("hunter");
    private static ResourceLocation texture(String role) {
        return ResourceLocation.fromNamespaceAndPath("taczmanhunt", "textures/entity/" + role + ".png");
    }
    static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(HuntBot.TYPE.get(), BotRenderer::new);
    }

    private BotRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
    }

    @Override protected void setupRotations(HuntBot bot, com.mojang.blaze3d.vertex.PoseStack pose,
                                            float age, float yaw, float partial, float scale) {
        model.rightArmPose = bot.isAggressive() ? ArmPose.CROSSBOW_HOLD : ArmPose.ITEM;
        model.leftArmPose = bot.isAggressive() ? ArmPose.EMPTY :
                bot.getOffhandItem().isEmpty() ? ArmPose.EMPTY : ArmPose.ITEM;
        super.setupRotations(bot, pose, age, yaw, partial, scale);
    }

    @Override public ResourceLocation getTextureLocation(HuntBot bot) {
        return bot.runner() ? RUNNER : HUNTER;
    }
}
