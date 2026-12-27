# 20. Critical Cities

> **CSES 1703** · [Task page](https://cses.fi/problemset/task/1703)
> **Difficulty** ★★★★★ · **Pattern** s-t dominators by interval sweep
> **LeetCode cousin** none — pure CP (LC 1192 *Critical Connections* is the
> undirected bridge analogue, and far easier)
> **Harness** FastIO required

## 1. The problem

There are `n` cities and `m` one-way flights. A city is **critical** if every
route from city 1 to city `n` passes through it — cities 1 and `n` included.
List them.

**Input.** First line `n` and `m`; then `m` lines `a b`, a flight `a → b`.

**Output.** First `k`, the number of critical cities; then those `k` cities in
increasing order.

| Quantity | Bound |
|---|---|
| `n` (cities) | `2 ≤ n ≤ 10⁵` |
| `m` (flights) | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Graph | directed, cycles allowed |
| Time limit | 1.00 s |

**Example**

```
Input                    Output
5 5                      3
1 2                      1 2 5
2 3
2 4
3 5
4 5
```

The two routes are `1→2→3→5` and `1→2→4→5`. Both contain 1, 2 and 5; city 3
is dodged by flying through 4, and city 4 by flying through 3.

## 2. What is really being asked

**This is the dominator problem in a costume.** City `v` is critical exactly
when deleting `v` makes `n` unreachable from 1 — `v` dominates `n` in the flow
graph rooted at 1. The textbook tool is Lengauer–Tarjan: 200 lines of
semidominators and link-eval forests. You do not need it, because you want the
dominators of **one** target, not the whole dominator tree.

**The structure that rescues you: critical cities are totally ordered.** If
route `Q` visits `v` before `u` while route `P` visits `u` before `v`, splice
the prefix of `Q` up to `v` onto the suffix of `P` after `v`. Neither piece
contains `u` (both `P` and `Q` are simple), so that splice is a route dodging
`u`, and `u` was not critical.

**So every critical city lies on any single route you like.** Grab one route
`P` by BFS; the answer is a subset of it, and the problem collapses to: *for
each city on `P`, does a detour skip it?*

**Two ideas compose here.** A **BFS witness path** turns a graph question into
a question about positions `0 … k`, and an **interval-cover sweep** (difference
array) answers all `k + 1` positions in one pass.

## 3. Brute force

**The honest first idea.** For each city `v`, delete it and BFS from 1: if `n`
is no longer reachable, `v` is critical.

**Cost.** One `O(n + m)` BFS per city.

```
n · (n + m) = 10⁵ × 3·10⁵ = 3·10¹⁰ operations
Java does ~10⁸ simple ops/s  ⇒  ~300 s  ⇒  TLE (limit 1.00 s)
```

**The clever-looking fix that is wrong here.** On a DAG you can count routes:
`cnt1[v]` routes from 1 to `v`, `cnt2[v]` from `v` to `n`, and `v` is critical
iff `cnt1[v] · cnt2[v] = total`, all modulo a random prime to keep the numbers
small. Lovely — and useless here, because the graph may contain cycles and
then the route count is infinite. Reach for it only when a DAG is guaranteed.

## 4. Optimal approach

Fix one route `P = p₀ p₁ … p_k` with `p₀ = 1` and `p_k = n` (a BFS tree path).
Call the cities on it **on-path**, everything else **off-path**.

**The detour lemma.** `p_i` is *not* critical iff some walk leaves `P` at
`p_a` with `a < i` and rejoins at `p_b` with `b > i`, using **only off-path
cities in between** (a single chord edge `p_a → p_b` counts as the empty
in-between).

*Why.* Take any route `W` that avoids `p_i`. List the on-path cities `W`
visits in order; the first is `p₀` (index `0 < i`) and the last is `p_k`
(index `k > i`), and none has index `i`. So two consecutive ones straddle `i`,
and the stretch between them touches only off-path cities. Conversely, prefix
of `P` + detour + suffix of `P` is a route missing `p_i`, because the prefix
stops before index `i` and the suffix starts after it.

```
 idx:    0      1      2      3      4      5
  P:    (1) -> (2) -> (3) -> (4) -> (6) -> (7)
                 │                    ▲
                 └──► 8 ──► 9 ────────┘     detour: A=1, B=4
                                            covers idx 2 and 3
 sweep: 0  0  1  1  0  0    ⇒  critical = idx 0,1,4,5
```

**Step 1 — widest detour per off-path city.** For off-path `u` define

```
A(u) = smallest a such that p_a reaches u using only off-path
       cities after the first hop
B(u) = largest  b such that u reaches p_b the same way
```

**Read it as:** `A(u)` is the earliest point of `P` from which you can slip off
the route and get to `u`; `B(u)` is the latest point at which you can slip back
on. Taking the extreme of each gives the widest detour through `u`, and any
narrower detour through `u` is contained in it — so only the extremes matter.

- `A(u)`, `B(u)` — indices into `P`, not city numbers
- "only off-path cities" — the detour must not touch `P` in the middle, or it
  would be two shorter detours instead

**Step 2 — compute them in `O(n + m)`.** Walk `a = 0, 1, …, k` in *increasing*
order; from each `p_a` flood-fill forward through off-path cities that have no
`A` yet, stamping `A = a`. First stamp wins, so every city gets its minimum.
Mirror it for `B`: walk `b = k, k−1, …, 0` in *decreasing* order and flood-fill
backwards along reversed edges. Both fills use an explicit `int[]` stack —
`n = 10⁵` would overflow a recursive DFS (toolkit trap 5).

**Step 3 — sweep.** Every off-path `u` with `B(u) > A(u)` covers the open
range, and so does every chord `p_x → p_y` with `y > x + 1`:

```
diff[A(u) + 1]++ ,  diff[B(u)]--        (detour through u)
diff[x + 1]++    ,  diff[y]--           (chord p_x -> p_y)
cover(i) = diff[0] + diff[1] + … + diff[i]
p_i is critical  ⇔  cover(i) = 0
```

**Read it as:** each detour paints the indices strictly between its endpoints
as dodgeable; a city survives only where the paint count is zero.

- `diff` — the classic difference array: `+1` where a range starts, `−1` one
  past where it ends, prefix-summed at the end
- open range — a detour from `p_a` to `p_b` skips `p_{a+1} … p_{b−1}` only; it
  cannot save you from `p_a` or `p_b` themselves

**Invariant.** After the sweep reaches index `i`, `cover(i)` is exactly the
number of detours that step over position `i`, so the test is a single
comparison per city.

**Why cycles never bother this.** Nothing above assumed acyclicity. A back
chord `p₅ → p₃` has `y < x`, paints nothing, and indeed cannot help you move
forward. Contrast the tempting wrong move — *"condense the SCCs and call every
non-singleton SCC uncritical"* — on `1→2, 2→3, 3→4, 4→2, 4→5`: cities 2, 3, 4
form an SCC, yet all five cities are critical, because the only way from 2 to
the exit 4 runs through 3.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        int[] fs = new int[n + 2], rs = new int[n + 2];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            fs[a + 1]++; rs[b + 1]++;
        }
        for (int v = 1; v <= n; v++) {
            fs[v + 1] += fs[v]; rs[v + 1] += rs[v];
        }
        int[] fp = fs.clone(), rp = rs.clone();
        int[] fadj = new int[m], radj = new int[m];
        for (int i = 0; i < m; i++) {
            fadj[fp[ea[i]]++] = eb[i];
            radj[rp[eb[i]]++] = ea[i];
        }
        int[] par = new int[n + 1];
        int[] q = new int[n + 1];
        boolean[] vis = new boolean[n + 1];
        int qh = 0, qt = 0;
        q[qt++] = 1; vis[1] = true;
        while (qh < qt) {
            int v = q[qh++];
            for (int e = fs[v]; e < fs[v + 1]; e++) {
                int w = fadj[e];
                if (vis[w]) continue;
                vis[w] = true; par[w] = v; q[qt++] = w;
            }
        }
        if (!vis[n]) { io.println(0); io.flush(); return; }
        int len = 0;
        for (int v = n; v != 0; v = par[v]) len++;
        int[] path = new int[len];
        int t = len - 1;
        for (int v = n; v != 0; v = par[v]) path[t--] = v;
        int[] idx = new int[n + 1];
        Arrays.fill(idx, -1);
        for (int i = 0; i < len; i++) idx[path[i]] = i;
        int k = len - 1;

        int[] A = new int[n + 1], B = new int[n + 1];
        Arrays.fill(A, -1); Arrays.fill(B, -1);
        int[] stk = new int[n + 1];
        flood(path, fs, fadj, idx, A, stk, true);   // earliest exit
        flood(path, rs, radj, idx, B, stk, false);  // latest re-entry
        int[] diff = new int[len + 2];
        for (int u = 1; u <= n; u++) {
            if (idx[u] < 0 && A[u] >= 0 && B[u] > A[u]) {
                diff[A[u] + 1]++; diff[B[u]]--;
            }
        }
        for (int i = 0; i < m; i++) {
            int x = idx[ea[i]], y = idx[eb[i]];
            if (x >= 0 && y > x + 1) { diff[x + 1]++; diff[y]--; }
        }
        boolean[] crit = new boolean[n + 1];
        int cover = 0, cnt = 0;
        for (int i = 0; i <= k; i++) {
            cover += diff[i];
            if (cover == 0) { crit[path[i]] = true; cnt++; }
        }
        io.println(cnt);
        StringBuilder out = new StringBuilder();
        for (int v = 1; v <= n; v++) {
            if (crit[v]) { out.append(v).append(' '); }
        }
        if (out.length() > 0) out.setLength(out.length() - 1);
        io.println(out);
        io.flush();
    }

    // stamp every off-path city with the extreme path index from
    // which it is reachable without touching the path in between
    static void flood(int[] path, int[] st, int[] adj, int[] idx,
                      int[] val, int[] stk, boolean fwd) {
        int k = path.length - 1;
        for (int j = 0; j <= k; j++) {
            int a = fwd ? j : k - j;    // order picks the extreme
            int v = path[a];
            for (int e = st[v]; e < st[v + 1]; e++) {
                int u = adj[e];
                if (idx[u] >= 0 || val[u] != -1) continue;
                int sp = 0; val[u] = a; stk[sp++] = u;
                while (sp > 0) {            // iterative flood fill
                    int x = stk[--sp];
                    for (int e2 = st[x]; e2 < st[x + 1]; e2++) {
                        int y = adj[e2];
                        if (idx[y] < 0 && val[y] == -1) {
                            val[y] = a; stk[sp++] = y;
                        }
                    }
                }
            }
        }
    }

    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Delete-and-BFS each city | `O(n(n+m))` | `O(n+m)` | ~300 s, TLE |
| Route counting mod p | `O(n+m)` | `O(n)` | DAGs only, wrong here |
| Lengauer–Tarjan dominators | `O(m log n)` | `O(n+m)` | AC, ~200 lines |
| BFS path + sweep | `O(n + m)` | `O(n + m)` | ~0.10 s, AC |

## 7. Gotchas

- **Any route works, but it must be one route.** The BFS tree path is simple
  by construction. Stitching together edges from different searches can give a
  walk that repeats a city, and every index argument above then collapses.
- **The detour must avoid `P` in the middle.** If a flood-fill is allowed to
  pass through on-path cities it will invent detours that do not exist, and
  cities will be dropped from the answer. The `idx[u] < 0` test is the guard.
- **Stamp `A` in increasing order and `B` in decreasing order.** Flood-filling
  in the wrong order gives *some* valid detour instead of the *widest* one,
  which under-paints the sweep and reports non-critical cities as critical.
- **Recursion depth.** A route can be `10⁵` cities long and the flood-fills
  as deep; `flood` uses an `int[] stk`, never recursion. Chords of length 1
  (`y = x + 1`) paint nothing and are filtered for clarity.
- **Output shape.** Two lines: the count, then the cities ascending, separated
  by single spaces. Build them in the `StringBuilder`, never `println` per
  city (toolkit trap 2).

## 8. Interview angle

- **The interviewer is testing whether you recognise dominators** — and then
  whether you notice you need them for one target only. "This is
  Lengauer–Tarjan" earns a nod; "they all lie on any one route, so I can
  sweep" earns the offer.
- **Expect "what if the graph is a DAG?"** Then the route-counting hash is two
  lines of DP and is the answer they want; the sweep still works. Knowing
  which assumption buys which shortcut is the point of the question.
- **Expect "now give me the critical *flights*."** Same shape: an edge is
  critical iff it lies on the route and no detour covers the gap it spans —
  the sweep changes from testing indices to testing the gaps between them.
- **Transfers to** LC 1192 *Critical Connections in a Network* (bridges — the
  undirected, edge-flavoured cousin) and to any "must-use node" question in a
  build or dependency graph.
