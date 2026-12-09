const float HOTBAR_EPSILON = 0.03;

bool isHotbarGui() {
    return ProjMat[0][0] > 0.0 && abs(ProjMat[1][1]) > 0.00001
        && abs(ProjMat[2][3]) < 0.00001 && abs(ProjMat[3][3] - 1.0) < 0.00001
        && abs(ProjMat[3][0] + 1.0) < 0.00001
        && abs(abs(ProjMat[3][1]) - 1.0) < 0.00001
        && abs(ModelViewMat[3][2] + 11000.0) < 0.01;
}

// 1.21.6 advances depth by 0.01 per GUI layer; later versions use whole layers.
bool hotbarAtlasDepth(float depth) {
    if (HOTBAR_LAYERED) return depth >= -HOTBAR_EPSILON && depth <= 32.0;
    return abs(depth) < HOTBAR_EPSILON;
}

vec2 hotbarGuiSize() {
    return ceil(2.0 / abs(vec2(ProjMat[0][0], ProjMat[1][1])) - vec2(0.001));
}

vec2 hotbarOrigin(vec2 guiSize) {
    return vec2(floor(guiSize.x * 0.5) - 88.0, guiSize.y - 19.0);
}

vec2 hotbarPanelOrigin(vec2 guiSize) {
    return floor(guiSize * HOTBAR_ANCHOR) + HOTBAR_PANEL_OFFSET;
}

bool isHotbarSlot(int slot) {
    return slot >= 0 && slot < 9;
}

bool hotbarVisible(int slot) {
    if (!isHotbarSlot(slot)) return false;
    return HOTBAR_VISIBLE[slot];
}

vec2 hotbarTarget(int slot, vec2 guiSize) {
    return hotbarPanelOrigin(guiSize) + HOTBAR_POSITIONS[slot];
}

void placeHotbarVertex(inout vec3 pos, int slot, vec2 guiSize) {
    if (!isHotbarSlot(slot)) return;
    if (!hotbarVisible(slot)) {
        pos.xy = vec2(-4096.0);
        return;
    }
    vec2 source = hotbarOrigin(guiSize) + vec2(float(slot) * 20.0, 0.0);
    pos.xy += hotbarTarget(slot, guiSize) - source;
}

int hotbarSlot(float localX) {
    return int(floor((localX + HOTBAR_EPSILON) / 20.0));
}

bool hotbarNear(float a, float b) {
    return abs(a - b) < HOTBAR_EPSILON;
}
