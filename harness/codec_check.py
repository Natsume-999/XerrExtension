"""Decode-side regression for ColorCodec v4.

Mirrors the arithmetic in ColorCodec.encode / decode so the Kotlin and GLSL
implementations can be compared against the same reference.
"""

from __future__ import annotations

X_STEP = 192
Y_STEP = 256
PAGE_BIAS = 8
PAGE_MIN = -8
PAGE_MAX = 7


def floor_div(a: int, b: int) -> int:
    return a // b if (a >= 0) == (b > 0) else -((-a) // b)


def encode(x: int, y: int) -> str:
    px = floor_div(x + 96, X_STEP)
    py = floor_div(y + 128, Y_STEP)
    x_low = x - px * X_STEP
    y_low = y - py * Y_STEP
    r = max(64, min(255, 160 + x_low))
    g = max(0, min(255, 128 + y_low))
    b = ((max(0, min(15, px + PAGE_BIAS)) << 4) | max(0, min(15, py + PAGE_BIAS)))
    return f"#{r:02X}{g:02X}{b:02X}"


def decode(hex_value: str) -> tuple[int, int]:
    s = hex_value.lstrip("#")
    r, g, b = (int(s[i:i + 2], 16) for i in (0, 2, 4))
    px = ((b >> 4) & 0x0F) - PAGE_BIAS
    py = (b & 0x0F) - PAGE_BIAS
    return r - 160 + px * X_STEP, g - 128 + py * Y_STEP


def overflow(x: int, y: int) -> str | None:
    x_min = -96 + PAGE_MIN * X_STEP
    x_max = 95 + PAGE_MAX * X_STEP
    y_min = -128 + PAGE_MIN * Y_STEP
    y_max = 127 + PAGE_MAX * Y_STEP
    if not x_min <= x <= x_max:
        return f"x={x} out of {x_min}..{x_max}"
    if not y_min <= y <= y_max:
        return f"y={y} out of {y_min}..{y_max}"
    return None


def main() -> None:
    cases = [
        (0, 0), (140, 18), (-96, -128), (95, 127),
        (-288, -384), (287, 383), (1439, 1919), (-1632, -2176),
    ]
    for x, y in cases:
        assert overflow(x, y) is None, (x, y, overflow(x, y))
        hex_value = encode(x, y)
        dx, dy = decode(hex_value)
        assert (dx, dy) == (x, y), f"roundtrip failed {(x, y)} -> {hex_value} -> {(dx, dy)}"
        r = int(hex_value[1:3], 16)
        assert r >= 64, f"shadow filter broken: {hex_value}"
        print(f"PASS {x:>6},{y:>6} -> {hex_value}")
    print("all roundtrips OK")


if __name__ == "__main__":
    main()
