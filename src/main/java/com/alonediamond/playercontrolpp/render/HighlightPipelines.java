package com.alonediamond.playercontrolpp.render;

import com.alonediamond.playercontrolpp.mixin.client.MixinRenderTypeAccessor;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;

//#if MC >= 260300
//$$ import com.mojang.renderpearl.api.pipeline.BlendFunction;
//$$ import com.mojang.renderpearl.api.pipeline.ColorTargetState;
//$$ import com.mojang.renderpearl.api.pipeline.CompareOp;
//$$ import com.mojang.renderpearl.api.pipeline.DepthStencilState;
//$$ import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
//$$ import com.mojang.renderpearl.api.pipeline.RenderPipeline;
//$$ import net.minecraft.client.renderer.BindGroupLayouts;
//#elseif MC >= 260200
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import net.minecraft.client.renderer.BindGroupLayouts;
//#elseif MC >= 260000
//$$ import com.mojang.blaze3d.pipeline.BlendFunction;
//$$ import com.mojang.blaze3d.pipeline.ColorTargetState;
//$$ import com.mojang.blaze3d.pipeline.DepthStencilState;
//$$ import com.mojang.blaze3d.pipeline.RenderPipeline;
//$$ import com.mojang.blaze3d.platform.CompareOp;
//$$ import com.mojang.blaze3d.shaders.UniformType;
//$$ import com.mojang.blaze3d.vertex.VertexFormat;
//#elseif MC >= 12111
//$$ import com.mojang.blaze3d.pipeline.BlendFunction;
//$$ import com.mojang.blaze3d.pipeline.RenderPipeline;
//$$ import com.mojang.blaze3d.platform.DepthTestFunction;
//$$ import com.mojang.blaze3d.shaders.UniformType;
//$$ import com.mojang.blaze3d.vertex.VertexFormat;
//#endif

//#if MC >= 12111
import com.alonediamond.playercontrolpp.Playercontrolpp;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
//#else
//$$ import net.minecraft.client.renderer.RenderType;
//#endif

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 高亮使用半透明四边形。穿墙时只画朝外的正面，避免背面重复混合导致透明度加倍。
 * 1.21.10 及以前复用原版文字背景的穿墙类型，顶点需要额外提供光照。
 * 1.21.11 起用 {@link MixinRenderTypeAccessor} 调用包内工厂，分别缓存两种深度状态。
 */
public final class HighlightPipelines {
    private static final Logger LOGGER = LoggerFactory.getLogger("PlayerControlpp/Highlight");

    private static RenderType normalType;
    private static RenderType throughWallsType;

    private HighlightPipelines() {}

    public static synchronized RenderType boxType(boolean throughWalls) {
        if (throughWalls) {
            if (throughWallsType == null) {
                throughWallsType = createBoxType(true);
            }
            return throughWallsType;
        }
        if (normalType == null) {
            normalType = createBoxType(false);
        }
        return normalType;
    }

    private static RenderType createBoxType(boolean throughWalls) {
        //#if MC >= 12111
        String path = throughWalls ? "highlight_box_through_walls" : "highlight_box";
        try {
            Identifier location = Playercontrolpp.id(path);
            return MixinRenderTypeAccessor.playercontrolpp$create(
                    location.toString(),
                    RenderSetup.builder(buildPipeline(location, throughWalls)).createRenderSetup());
        } catch (Throwable t) {
            LOGGER.warn("高亮管线 {} 创建失败，退回原版 debugQuads：{}", path, t.toString());
            return RenderTypes.debugQuads();
        }
        //#else
        //$$ return throughWalls ? RenderType.textBackgroundSeeThrough() : RenderType.debugQuads();
        //#endif
    }

    //#if MC >= 12111
    private static RenderPipeline buildPipeline(Identifier location, boolean throughWalls) {
        //#if MC >= 260300
        //$$ return RenderPipeline.builder()
        //$$         .withLocation(location)
        //$$         .withBindGroupLayout(BindGroupLayouts.GLOBALS)
        //$$         .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        //$$         .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        //$$         .withVertexShader("core/position_color")
        //$$         .withFragmentShader("core/position_color")
        //$$         .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        //$$         .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
        //$$         .withPrimitiveTopology(PrimitiveTopology.QUADS)
        //$$         .withDepthStencilState(new DepthStencilState(throughWalls ? CompareOp.ALWAYS_PASS : CompareOp.GREATER_THAN_OR_EQUAL, false))
        //$$         .withCull(throughWalls)
        //$$         .build();
        //#elseif MC >= 260200
        // 26.2 起改用 bind group + 顶点绑定描述管线，深度比较也换成了反向深度。
        return RenderPipeline.builder()
                .withLocation(location)
                .withBindGroupLayout(BindGroupLayouts.GLOBALS)
                .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
                .withVertexShader("core/position_color")
                .withFragmentShader("core/position_color")
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withDepthStencilState(new DepthStencilState(throughWalls ? CompareOp.ALWAYS_PASS : CompareOp.GREATER_THAN_OR_EQUAL, false))
                .withCull(throughWalls)
                .build();
        //#elseif MC >= 260000
        //$$ return RenderPipeline.builder()
        //$$         .withLocation(location)
        //$$         .withVertexShader("core/position_color")
        //$$         .withFragmentShader("core/position_color")
        //$$         .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
        //$$         .withUniform("Projection", UniformType.UNIFORM_BUFFER)
        //$$         .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        //$$         .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
        //$$         .withDepthStencilState(new DepthStencilState(throughWalls ? CompareOp.ALWAYS_PASS : CompareOp.LESS_THAN_OR_EQUAL, false))
        //$$         .withCull(throughWalls)
        //$$         .build();
        //#else
        //$$ return RenderPipeline.builder()
        //$$         .withLocation(location)
        //$$         .withVertexShader("core/position_color")
        //$$         .withFragmentShader("core/position_color")
        //$$         .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
        //$$         .withUniform("Projection", UniformType.UNIFORM_BUFFER)
        //$$         .withBlend(BlendFunction.TRANSLUCENT)
        //$$         .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
        //$$         .withDepthTestFunction(throughWalls ? DepthTestFunction.NO_DEPTH_TEST : DepthTestFunction.LEQUAL_DEPTH_TEST)
        //$$         .withDepthWrite(false)
        //$$         .withCull(throughWalls)
        //$$         .build();
        //#endif
    }
    //#endif
}
