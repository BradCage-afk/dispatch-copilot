#!/usr/bin/env python3
"""Build resources/data/road_graph.json from an Overpass export of Bengaluru main roads.

Input : tools/cache/roads.json  (Overpass JSON: ways with highway tags + their nodes)
Output: src/main/resources/data/road_graph.json

The graph is undirected (one-way restrictions are ignored, a documented simplification).
Chains of degree-2 nodes are contracted into a single edge that keeps its intermediate
geometry (simplified with Douglas-Peucker at ~15 m) so routes still follow the road.
Only the largest connected component is kept. Road data (c) OpenStreetMap contributors, ODbL.
"""
import json, math, sys, collections, pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = ROOT / "tools/cache/roads.json"
DST = ROOT / "src/main/resources/data/road_graph.json"

# Free-flow urban speeds in km/h by road class (before the time-of-day multiplier).
SPEED = {"motorway": 55, "trunk": 40, "primary": 32, "secondary": 26,
         "motorway_link": 35, "trunk_link": 30, "primary_link": 25}


def hav(a, b):
    R = 6371000.0
    la1, lo1, la2, lo2 = map(math.radians, (a[0], a[1], b[0], b[1]))
    h = math.sin((la2 - la1) / 2) ** 2 + math.cos(la1) * math.cos(la2) * math.sin((lo2 - lo1) / 2) ** 2
    return 2 * R * math.asin(min(1, math.sqrt(h)))


def dp(points, eps_m=15.0):
    """Douglas-Peucker on lat/lon using a local planar projection."""
    if len(points) < 3:
        return points
    lat0 = math.radians(points[0][0])
    xy = [((p[1]) * 111320 * math.cos(lat0), p[0] * 110540) for p in points]

    def rec(i, j, keep):
        (x1, y1), (x2, y2) = xy[i], xy[j]
        dx, dy = x2 - x1, y2 - y1
        L = math.hypot(dx, dy) or 1e-9
        best, idx = -1, -1
        for k in range(i + 1, j):
            d = abs(dy * xy[k][0] - dx * xy[k][1] + x2 * y1 - y2 * x1) / L
            if d > best:
                best, idx = d, k
        if best > eps_m:
            rec(i, idx, keep); keep.add(idx); rec(idx, j, keep)

    keep = {0, len(points) - 1}
    rec(0, len(points) - 1, keep)
    return [points[k] for k in sorted(keep)]


def main():
    data = json.loads(SRC.read_text())
    coords, ways = {}, []
    for el in data["elements"]:
        if el["type"] == "node":
            coords[el["id"]] = (el["lat"], el["lon"])
        elif el["type"] == "way":
            ways.append((el["nodes"], SPEED.get(el.get("tags", {}).get("highway"), 25)))

    # Count how many way-segments touch each node; endpoints and junctions are graph vertices.
    deg = collections.Counter()
    ends = set()
    for nodes, _ in ways:
        ends.add(nodes[0]); ends.add(nodes[-1])
        for n in nodes:
            deg[n] += 1
    vertex = lambda n: n in ends or deg[n] > 1

    edges = {}  # (a,b) -> (length, speed, geometry)
    for nodes, speed in ways:
        nodes = [n for n in nodes if n in coords]
        start = 0
        for i in range(1, len(nodes)):
            if vertex(nodes[i]) or i == len(nodes) - 1:
                seg = nodes[start:i + 1]
                a, b = seg[0], seg[-1]
                if a != b:
                    pts = [coords[n] for n in seg]
                    length = sum(hav(pts[k], pts[k + 1]) for k in range(len(pts) - 1))
                    key = (min(a, b), max(a, b))
                    if key not in edges or edges[key][0] > length:
                        geo = pts if a == key[0] else pts[::-1]
                        edges[key] = (length, speed, geo)
                start = i

    # Largest connected component.
    adj = collections.defaultdict(list)
    for a, b in edges:
        adj[a].append(b); adj[b].append(a)
    seen, best = set(), []
    for s in adj:
        if s in seen:
            continue
        comp, stack = [], [s]
        seen.add(s)
        while stack:
            u = stack.pop(); comp.append(u)
            for v in adj[u]:
                if v not in seen:
                    seen.add(v); stack.append(v)
        if len(comp) > len(best):
            best = comp
    keep = set(best)

    # Contract degree-2 vertices inside the component (they appear where two ways meet end to end).
    ids = {n: i for i, n in enumerate(sorted(keep))}
    out_nodes = [[round(coords[n][0], 5), round(coords[n][1], 5)] for n in sorted(keep)]
    out_edges = []
    for (a, b), (length, speed, geo) in edges.items():
        if a in keep and b in keep:
            mid = [[round(p[0], 5), round(p[1], 5)] for p in dp(geo)[1:-1]]
            out_edges.append([ids[a], ids[b], round(length), speed, mid])

    DST.write_text(json.dumps({
        "attribution": "Road data (c) OpenStreetMap contributors, ODbL. Simplified, undirected.",
        "nodes": out_nodes, "edges": out_edges}, separators=(",", ":")))
    print(f"ways={len(ways)} vertices={len(out_nodes)} edges={len(out_edges)} "
          f"bytes={DST.stat().st_size}", file=sys.stderr)


if __name__ == "__main__":
    main()
