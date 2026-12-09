int xextHotbarDecorationSlot(vec2 local) {
    int slot = hotbarSlot(local.x);
    if (!isHotbarSlot(slot)) {
        return -1;
    }
    float x = local.x - float(slot) * 20.0;
    float y = local.y;
    ivec4 rgba = ivec4(round(Color * 255.0));

    // Cooldown fill is 0x7fffffff and stays anchored to the icon's bottom.
    bool cooldown = all(equal(rgba, ivec4(255, 255, 255, 127)))
        && (hotbarNear(x, 0.0) || hotbarNear(x, 16.0))
        && y >= -HOTBAR_EPSILON && y <= 16.0 + HOTBAR_EPSILON
        && hotbarNear(y, round(y));
    // The item bar is a 13x2 black rail with a 0..13x1 opaque colored fill.
    bool rail = all(equal(rgba, ivec4(0, 0, 0, 255)))
        && (hotbarNear(x, 2.0) || hotbarNear(x, 15.0))
        && (hotbarNear(y, 13.0) || hotbarNear(y, 15.0));
    bool bar = rgba.a == 255 && x >= 2.0 - HOTBAR_EPSILON
        && x <= 15.0 + HOTBAR_EPSILON && hotbarNear(x, round(x))
        && (hotbarNear(y, 13.0) || hotbarNear(y, 14.0));
    return cooldown || rail || bar ? slot : -1;
}

void xextHotbarDecoration(inout vec3 pos) {
    bool depth = HOTBAR_CLASSIC ? hotbarNear(pos.z, 200.0) : hotbarAtlasDepth(pos.z);
    if (isHotbarGui() && depth) {
        vec2 guiSize = hotbarGuiSize();
        placeHotbarVertex(pos, xextHotbarDecorationSlot(pos.xy - hotbarOrigin(guiSize)), guiSize);
    }
}
