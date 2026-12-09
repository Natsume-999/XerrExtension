// Vanilla's 24x23 selection starts at (slotX - 4, slotY - 4).
int xextHotbarSelectedSlot(vec2 local) {
    if (!hotbarNear(local.y, -4.0) && !hotbarNear(local.y, 19.0)) {
        return -1;
    }
    float leftIndex = round((local.x + 4.0) / 20.0);
    if (hotbarNear(local.x, leftIndex * 20.0 - 4.0)) {
        return int(leftIndex);
    }
    float rightIndex = round((local.x - 20.0) / 20.0);
    return hotbarNear(local.x, rightIndex * 20.0 + 20.0) ? int(rightIndex) : -1;
}

bool xextHotbarBackdropCorner(vec2 local) {
    return (hotbarNear(local.x, -3.0) || hotbarNear(local.x, 179.0))
        && (hotbarNear(local.y, -3.0) || hotbarNear(local.y, 19.0));
}

int xextHotbarItemSlot(vec2 local) {
    int slot = hotbarSlot(local.x);
    if (!isHotbarSlot(slot)) {
        return -1;
    }

    // The pickup animation scales a 16x16 icon around (8, 12).
    vec2 relative = local - vec2(float(slot) * 20.0 + 8.0, 12.0);
    float scaleX = abs(relative.x) / 8.0;
    if (scaleX < 0.49 || scaleX > 1.0 + HOTBAR_EPSILON / 8.0) {
        return -1;
    }
    float scaleY = 0.5 * (1.0 + 1.0 / scaleX);
    float sideY = relative.y < 0.0 ? -12.0 : 4.0;
    return hotbarNear(relative.y, sideY * scaleY) ? slot : -1;
}

void xextHotbarTextured(inout vec3 pos) {
    if (!isHotbarGui() || !all(greaterThan(Color, vec4(0.999)))) return;
    if (HOTBAR_CLASSIC ? !hotbarNear(pos.z, -90.0) : !hotbarAtlasDepth(pos.z)) return;
    vec2 guiSize = hotbarGuiSize();
    vec2 local = pos.xy - hotbarOrigin(guiSize);
    int selectedSlot = xextHotbarSelectedSlot(local);
    if (isHotbarSlot(selectedSlot)) {
        // The extension art is 24x24. Keep the original top-left and expand only the bottom edge.
        if (hotbarVisible(selectedSlot) && hotbarNear(local.y, 19.0)) {
            pos.y += 1.0;
        }
        placeHotbarVertex(pos, selectedSlot, guiSize);
    } else if (xextHotbarBackdropCorner(local)) {
        pos.xy = hotbarPanelOrigin(guiSize) + step(vec2(0.0), local) * HOTBAR_PANEL_SIZE;
    } else if (!HOTBAR_CLASSIC) {
        placeHotbarVertex(pos, xextHotbarItemSlot(local), guiSize);
    }
}
