package net.minecraft.client.model.player;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

public class PlayerCapeModel extends PlayerModel {
   private static final String CAPE = "cape";
   private final ModelPart cape = this.body.getChild("cape");

   public PlayerCapeModel(final ModelPart root) {
      super(root, false);
   }

   public static LayerDefinition createCapeLayer() {
      MeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, false);
      PartDefinition root = mesh.getRoot().clearRecursively();
      PartDefinition body = root.getChild("body");
      body.addOrReplaceChild(
         "cape",
         CubeListBuilder.create().texOffs(0, 0).addBox(-5.0F, 0.0F, -1.0F, 10.0F, 16.0F, 1.0F, CubeDeformation.NONE, 1.0F, 0.5F),
         PartPose.offsetAndRotation(0.0F, 0.0F, 2.0F, 0.0F, (float) Math.PI, 0.0F)
      );
      return LayerDefinition.create(mesh, 64, 64);
   }

   @Override
   public void setupAnim(final AvatarRenderState state) {
      super.setupAnim(state);
      float lean = state.capeLean;
      float lean2 = state.capeLean2;
      float flap = state.capeFlap;
      if (CastleClientBridge.getCastleBoolean("waveyCapes")) {
         // A light breeze at rest and a stronger, faster ripple while moving.
         float motion = Mth.clamp(state.walkAnimationSpeed * 8.0F
            + Math.abs(state.capeLean) * 0.015F, 0.0F, 1.0F);
         float phase = state.ageInTicks * 0.32F + state.walkAnimationPos * 0.85F;
         float wave = Mth.sin(phase) * (2.5F + 7.5F * motion);
         lean += wave * 0.65F;
         flap += Mth.cos(phase * 0.9F + 0.6F) * wave * 0.35F;
         lean2 += Mth.sin(phase * 0.63F + 1.1F) * wave * 0.45F;
      }
      this.cape
         .rotateBy(
            new Quaternionf()
               .rotateY((float) -Math.PI)
               .rotateX((6.0F + lean / 2.0F + flap) * (float) (Math.PI / 180.0))
               .rotateZ(lean2 / 2.0F * (float) (Math.PI / 180.0))
               .rotateY((180.0F - lean2 / 2.0F) * (float) (Math.PI / 180.0))
         );
   }
}
