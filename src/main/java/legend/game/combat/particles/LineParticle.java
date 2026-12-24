package legend.game.combat.particles;

import legend.core.MathHelper;
import legend.core.gte.MV;
import legend.core.memory.Method;
import legend.core.renderer.BufferUsage;
import legend.core.renderer.MeshObj;
import legend.core.renderer.PolyBuilder;
import legend.core.renderer.QueuedModelStandard;
import legend.core.renderer.Translucency;
import legend.core.renderer.VertexOrder;
import legend.game.combat.effects.EffectManagerData6c;
import legend.game.combat.effects.EffectManagerParams;
import legend.game.combat.types.BattleObject;
import legend.game.scripting.ScriptState;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Arrays;

import static legend.core.GameEngine.RENDERER;
import static legend.game.Graphics.centreScreenX_1f8003dc;
import static legend.game.Graphics.centreScreenY_1f8003de;
import static legend.game.combat.SEffe.FUN_800cfc20;

public class LineParticle extends ParticleEffectData98 {
  private final MV transforms = new MV();
  private final ParticleMetrics48 particleMetrics = new ParticleMetrics48();
  private final Vector3f tempColour = new Vector3f();
  private final Vector3f tempColourMod = new Vector3f();
  private final Vector3f tempStepColour = new Vector3f();
  @Nullable
  private MeshObj lineObj;
  @Nullable
  private PolyBuilder frameBuilder;

  public LineParticle(final ParticleManager manager, @Nullable final BattleObject parentBobj, final ParticleEffectData98Inner24 effectInner, final int type, final int count) {
    super(manager, parentBobj, effectInner, type, count);
  }

  @Override
  protected void init(final int flags) {
    this.countParticleSub_54 = (short)flags;

    //LAB_80101cb0
    for(int i = 0; i < this.countParticleInstance_50; i++) {
      final ParticleEffectInstance94 inst = this.particleArray_68[i];
      inst.subParticlePositionsArray_44 = new Vector3f[this.countParticleSub_54];
      Arrays.setAll(inst.subParticlePositionsArray_44, n -> new Vector3f().set(inst.particlePosition_50));
    }
  }

  @Override
  protected void reinitInstanceType(final EffectManagerData6c<EffectManagerParams.ParticleType> manager, final ParticleEffectInstance94 inst) {
    //LAB_80101160
    //LAB_80101170
    for(int i = 0; i < this.countParticleSub_54; i++) {
      inst.subParticlePositionsArray_44[i].set(inst.particlePosition_50);
    }
  }

  @Override
  public void render(final ScriptState<EffectManagerData6c<EffectManagerParams.ParticleType>> state) {
    final EffectManagerData6c<EffectManagerParams.ParticleType> manager = state.innerStruct_00;
    this.countFramesRendered_52++;

    if(this.countParticleInstance_50 != 0) {
      final ParticleMetrics48 particleMetrics = this.particleMetrics;
      this.frameBuilder = new PolyBuilder("Line particle", VertexOrder.TRIANGLES)
        .bufferUsage(BufferUsage.STREAMING)
        .translucency(Translucency.B_PLUS_F);

      //LAB_800fd8dc
      for(int i = 0; i < this.countParticleInstance_50; i++) {
        final ParticleEffectInstance94 inst = this.particleArray_68[i];

        if(inst.tick(manager)) {
          //LAB_800fd918
          for(int j = this.countParticleSub_54 - 1; j > 0; j--) {
            inst.subParticlePositionsArray_44[j].set(inst.subParticlePositionsArray_44[j - 1]);
          }

          //LAB_800fd950
          inst.subParticlePositionsArray_44[0].set(inst.particlePosition_50);
          inst.beforeRender(manager);

          final Vector3f colour = this.tempColour.zero();
          inst.tickAttributes(manager, colour);

          final Vector3f colourMod = this.tempColourMod;
          if((this.effectInner_08.particleInnerStuff_1c & 0x1000_0000) == 0 || (inst.flags_90 & 0x8) == 0) {
            //LAB_800fd9f4
            colourMod.set(0, 0, 0);
          } else {
            colourMod.set(colour).negate().div(2.0f);
          }

          //LAB_800fda00
          inst.flags_90 = inst.flags_90 & 0xffff_fff7 | (~(inst.flags_90 >>> 3) & 0x1) << 3;

          //LAB_800fda58
          //LAB_800fda90
          MathHelper.clamp(colour.add(colourMod), 0.0f, 0.5f);

          //LAB_800fdac8
          if((inst.flags_90 & 0x6) != 0) {
            particleMetrics.flags_00 = manager.params_10.flags_00 & 0x67ff_ffff | (inst.flags_90 >>> 1 & 0x3) << 28;
          } else {
            particleMetrics.flags_00 = manager.params_10.flags_00;
          }

          //LAB_800fdb14
          final Vector3f stepColour = this.tempStepColour;
          stepColour.set(colour).div(this.countParticleSub_54);

          float z = FUN_800cfc20(inst.managerRotation_68, inst.managerTranslation_2c, inst.subParticlePositionsArray_44[0], particleMetrics.p0) / 4;

          if(z + manager.params_10.z_22 >= 0xa0) {
            if(z + manager.params_10.z_22 >= 0xffe) {
              z = 0xffe - manager.params_10.z_22;
            }

            //LAB_800fdbc0
            particleMetrics.z_04 = z;

            //LAB_800fdbe4
            for(int k = 1; k < this.countParticleSub_54; k++) {
              particleMetrics.colour0_40.set(colour.x, colour.y, colour.z);
              colour.sub(stepColour);
              particleMetrics.colour1_44.set(colour.x, colour.y, colour.z);

              FUN_800cfc20(inst.managerRotation_68, inst.managerTranslation_2c, inst.subParticlePositionsArray_44[k], particleMetrics.p1);
              this.renderLineParticles(manager, particleMetrics);
              particleMetrics.p0.set(particleMetrics.p1);
            }
          }
        }
      }

      final int vertexCount = this.frameBuilder.count();
      if(vertexCount > 0) {
        this.lineObj = this.frameBuilder.buildOrUpdate(this.lineObj);
        this.transforms.transfer.set(0.0f, 0.0f, 0.0f);
        RENDERER.queueOrthoModel(this.lineObj, this.transforms, QueuedModelStandard.class)
          .vertices(0, vertexCount)
          .screenspaceOffset(centreScreenX_1f8003dc, centreScreenY_1f8003de);
      }
      this.frameBuilder = null;
    }

    //LAB_800fdd44
    if(this.scaleOrUseEffectAcceleration_6c) {
      this.effectAcceleration_70.mul(this.scaleParticleAcceleration_80);
    }

    //LAB_800fdda0
  }

  @Override
  public void destroy(final ScriptState<EffectManagerData6c<EffectManagerParams.ParticleType>> state) {
    super.destroy(state);
    if(this.lineObj != null) {
      this.lineObj.delete();
      this.lineObj = null;
    }
  }

  @Method(0x800fce10L)
  protected void renderLineParticles(final EffectManagerData6c<EffectManagerParams.ParticleType> manager, final ParticleMetrics48 particleMetrics) {
    if(particleMetrics.flags_00 >= 0 && this.frameBuilder != null) {
      final float dx = particleMetrics.p0.x - particleMetrics.p1.x;
      final float dy = particleMetrics.p0.y - particleMetrics.p1.y;
      final float lenSq = dx * dx + dy * dy;
      final float perpX;
      final float perpY;
      if(lenSq > 0.0f) {
        final float invLen = 1.0f / (float)Math.sqrt(lenSq);
        perpX = -dy * invLen;
        perpY = dx * invLen;
      } else {
        perpX = 0.0f;
        perpY = 1.0f;
      }

      final float z = (particleMetrics.z_04 + manager.params_10.z_22) * 4.0f;
      final float x0 = particleMetrics.p0.x;
      final float y0 = particleMetrics.p0.y;
      final float x1 = particleMetrics.p1.x;
      final float y1 = particleMetrics.p1.y;

      this.frameBuilder
        .addVertex(x0, y0, z)
        .rgb(particleMetrics.colour0_40)
        .addVertex(x0 + perpX, y0 + perpY, z)
        .addVertex(x1, y1, z)
        .rgb(particleMetrics.colour1_44)
        .addVertex(x0 + perpX, y0 + perpY, z)
        .rgb(particleMetrics.colour0_40)
        .addVertex(x1 + perpX, y1 + perpY, z)
        .rgb(particleMetrics.colour1_44)
        .addVertex(x1, y1, z);
    }

    //LAB_800fcf08
  }
}
