int xextHotbarCountSlot(vec2 local) {
    // Item-count digits sit on the 8-pixel glyph row inside a slot's icon quad.
    // Only the four visible slots are considered so ordinary GUI text elsewhere
    // on the screen is never treated as an item count.
    int slot = int(floor((local.x + HOTBAR_EPSILON) / 20.0));
    if (!isHotbarSlot(slot) || !hotbarVisible(slot)) return -1;
    float withinSlot = local.x - float(slot) * 20.0;
    if (withinSlot < 4.0 - HOTBAR_EPSILON || withinSlot > 19.0 + HOTBAR_EPSILON) return -1;
    if (!hotbarNear(local.y, 9.0) && !hotbarNear(local.y, 17.0)) return -1;
    return slot;
}

bool xextVanillaExperienceGlyph(vec3 pos, vec2 guiSize) {
    if (abs(pos.x - floor(guiSize.x * 0.5)) > 33.0) return false;
    float y = pos.y - (guiSize.y - 35.0);
    bool glyphEdge = abs(y - clamp(round(y), -1.0, 1.0)) < HOTBAR_EPSILON
        || abs(y - clamp(round(y), 7.0, 9.0)) < HOTBAR_EPSILON;
    if (!glyphEdge) return false;
    ivec4 rgba = ivec4(round(Color * 255.0));
    return rgba.a == 255
        && (all(equal(rgba.rgb, ivec3(128, 255, 32))) || all(equal(rgba.rgb, ivec3(0))));
}

void xextHotbarText(inout vec3 pos) {
    if (!isHotbarGui()) return;
    bool countLayer = HOTBAR_CLASSIC ? abs(pos.z - 200.0) < 0.05 : hotbarAtlasDepth(pos.z);
    bool hudLayer = HOTBAR_CLASSIC ? abs(pos.z) < 0.05 : hotbarAtlasDepth(pos.z);
    vec2 guiSize = hotbarGuiSize();
    if (HOTBAR_HIDE_STATUS && hudLayer && xextVanillaExperienceGlyph(pos, guiSize)) {
        pos.xy = vec2(-4096.0);
    } else if (HOTBAR_ENABLED) {
        int slot = countLayer ? xextHotbarCountSlot(pos.xy - hotbarOrigin(guiSize)) : -1;
        if (isHotbarSlot(slot)) placeHotbarVertex(pos, slot, guiSize);
    }
}
