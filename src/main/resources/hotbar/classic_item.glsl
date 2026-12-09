void xextHotbarClassicItem(inout vec3 pos) {
    // The old GUI submits transformed model vertices, not a 16x16 atlas quad.
    if (!isHotbarGui() || abs(pos.z - 150.0) > 16.0) {
        return;
    }
    vec2 guiSize = hotbarGuiSize();
    vec2 local = pos.xy - hotbarOrigin(guiSize);
    // Keep the pickup scale around y+12 and keep the model's original depth.
    if (local.y < -8.0 || local.y > 20.0) {
        return;
    }
    int slot = int(floor((local.x + 2.0) / 20.0));
    placeHotbarVertex(pos, slot, guiSize);
}
