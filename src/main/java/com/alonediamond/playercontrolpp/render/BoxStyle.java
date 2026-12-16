package com.alonediamond.playercontrolpp.render;

/** malilib 的颜色控件提供 RGB，不透明度统一按独立百分比读取。 */
public record BoxStyle(float red, float green, float blue, float alpha, boolean throughWalls) {
    public static BoxStyle of(int color, int opacity, boolean throughWalls) {
        return new BoxStyle((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F,
                (color & 255) / 255.0F, opacity / 100.0F, throughWalls);
    }
}
