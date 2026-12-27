# 11. Flight Discount

> **CSES 1195** · [Task page](https://cses.fi/problemset/task/1195)
> **Difficulty** ★★★☆☆ · **Pattern** Layered-state Dijkstra
> **LeetCode cousin** Cheapest Flights Within K Stops (LC 787) — the
> same "node × resource-left" state expansion
> **Harness** FastIO required

---

## 1. The problem

You fly from city `1` to city `n` over one-way flights, each with a
price. You hold one discount coupon that halves the price of exactly
one flight, rounding down. Find the cheapest possible total price.

**Input.** First line `n` and `m`. Then `m` lines `a b c` — a flight
from `a` to `b` costing `c`.

**Output.** One integer: the cheapest price.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `c` | `1 ≤ c ≤ 10⁹` |
| Guarantee | a route `1 → n` exists |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
3 4
1 2 3
2 3 1
1 3 7
2 1 5

Output
2
```

Route `1 → 2 → 3` costs `3 + 1 = 4` undiscounted. Spend the coupon on
the expensive leg: `⌊3/2⌋ + 1 = 1 + 1 = 2`. The direct flight `1 → 3`
discounted is `⌊7/2⌋ = 3`, worse.

---

## 2. What is really being asked

**A shortest path where "where am I" is no longer the whole state.**
Standing in city `5` with the coupon burned is a different situation
from standing in city `5` with it still in your pocket, and the two
deserve separate distances.

**So widen the node** to the pair `(city, coupon spent?)` — `2n`
states. Every original edge induces three edges on the widened graph,
all non-negative, so **Dijkstra applies unchanged**.

**That is the transferable idea, not the coupon.** "Shortest path with
a limited resource" — one refuel, `k` stops, two free rides — is
always the same move: multiply the node set by the resource state and
run the ordinary algorithm on the product graph.

---

## 3. Brute force

**The honest first idea: guess which flight gets the coupon.** For
each of the `m` flights, halve it, run Dijkstra on the modified graph,
keep the best answer. Obviously correct, and easy to say out loud.

**Cost.** Time `O(m · m log n)`, space `O(n + m)`.

```
m² · log₂n = 2·10⁵ × 2·10⁵ × 17 ≈ 6.8 × 10¹¹
Java ≈ 10⁸ simple ops/s  ⇒  ~6800 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** two hundred thousand Dijkstras is nearly two hours;
you have one second.

- `m` — flights, `2·10⁵`
- `log₂n ≈ 17` — the binary-heap factor at `n = 10⁵`

**The tempting wrong fix — discount the fattest edge of the plain
shortest path — is wrong.** The cheapest *undiscounted* route need not
be the cheapest *discounted* one: make `1 → 3` cost `5` and the plain
shortest route is the direct flight, yet `1 → 2 → 3` still wins at
`2` once the coupon is spent.

---

## 4. Optimal approach

Build two copies of the city graph. Layer `0` is "coupon still held",
layer `1` is "coupon already spent". Within a layer, flights cost full
price. Between layers, one-way and downward only, at half price.

```
   layer 0 — coupon in pocket
      ①───c──►②───c──►③
       ╲       ╲       ╲
        ⌊c/2⌋   ⌊c/2⌋   ⌊c/2⌋   one-way: burns the coupon
         ╲       ╲       ╲
      ①'──c──►②'──c──►③'
   layer 1 — coupon spent        ← read the answer at ③'
```

**Read it as:** a cross-layer edge is the *act* of using the coupon,
so it can happen at most once on any path, which is exactly the rule.

- `c` — the flight's full price
- `⌊c/2⌋` — floor of half the price; plain `c / 2` in Java, since
  `c ≥ 1` makes integer division the floor

**Steps.**

1. Encode state `s = city·2 + layer`, so `2n` states in one `long[]`.
2. `dist[1·2 + 0] = 0`, everything else `INF`; push the source.
3. Pop the cheapest state. From `(u, L)` and flight `u → v` of cost
   `c`, relax `(v, L)` at `+c`; if `L = 0`, also relax `(v, 1)` at
   `+ c/2`.
4. Answer `dist[n·2 + 1]`.

**Invariant.** When a state is popped for the first time, its `dist`
is final — the ordinary Dijkstra invariant, valid because every edge
in the product graph, including the halved ones, is non-negative.

**Why read layer 1 alone?** `c ≥ 1` gives `⌊c/2⌋ ≤ c`, so spending
the coupon never costs more, and `n ≥ 2` guarantees a flight to spend
it on. Layer 1 is always at least as good as layer 0.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static long[] hk;          // heap keys   (distances)
    static int[] hv;           // heap values (packed states)
    static int hn = 0;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m], ec = new int[m];
        int[] st = new int[n + 2];
        for (int i = 0; i < m; i++) {
            ea[i] = io.nextInt() - 1;
            eb[i] = io.nextInt() - 1;
            ec[i] = io.nextInt();
            st[ea[i] + 1]++;
        }
        for (int v = 0; v < n; v++) st[v + 1] += st[v];
        int[] pos = Arrays.copyOf(st, n + 1);
        int[] to = new int[m], w = new int[m];
        for (int i = 0; i < m; i++) {   // CSR: no object graph
            int p = pos[ea[i]]++;
            to[p] = eb[i];
            w[p] = ec[i];
        }

        final long INF = Long.MAX_VALUE / 4;
        long[] dist = new long[2 * n];
        Arrays.fill(dist, INF);
        dist[0] = 0;
        hk = new long[3 * m + 5];       // ≤ 3 pushes per flight
        hv = new int[3 * m + 5];
        push(0, 0);

        while (hn > 0) {
            long d = hk[0];
            int s = hv[0];
            pop();
            if (d > dist[s]) continue;  // stale heap entry
            int u = s >> 1, layer = s & 1;
            for (int e = st[u]; e < st[u + 1]; e++) {
                int v = to[e];
                long c = w[e];
                int keep = (v << 1) | layer;
                if (d + c < dist[keep]) {
                    dist[keep] = d + c;
                    push(d + c, keep);
                }
                if (layer == 0) {       // spend the coupon here
                    int spent = (v << 1) | 1;
                    long nd = d + c / 2;
                    if (nd < dist[spent]) {
                        dist[spent] = nd;
                        push(nd, spent);
                    }
                }
            }
        }
        io.println(dist[((n - 1) << 1) | 1]);
        io.flush();
    }

    static void push(long k, int v) {
        int i = hn++;
        hk[i] = k; hv[i] = v;
        while (i > 0) {
            int p = (i - 1) >> 1;
            if (hk[p] <= hk[i]) break;
            swap(p, i);
            i = p;
        }
    }

    static void pop() {
        hk[0] = hk[--hn]; hv[0] = hv[hn];
        int i = 0;
        while (true) {
            int l = 2 * i + 1, r = l + 1, s = i;
            if (l < hn && hk[l] < hk[s]) s = l;
            if (r < hn && hk[r] < hk[s]) s = r;
            if (s == i) break;
            swap(s, i);
            i = s;
        }
    }

    static void swap(int a, int b) {
        long tk = hk[a]; hk[a] = hk[b]; hk[b] = tk;
        int tv = hv[a]; hv[a] = hv[b]; hv[b] = tv;
    }

    // ---------- harness, 00-Java-Toolkit.md §3 ----------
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

---

## 6. Complexity

| Approach | Time | Space | Verdict at max m |
|---|---|---|---|
| Dijkstra per flight | `O(m² log n)` | `O(n+m)` | ~6800 s — TLE |
| Two-layer Dijkstra | `O(m log n)` | `O(n+m)` | ~0.2 s — AC |

`3m = 6·10⁵` heap pushes, each `log₂(6·10⁵) ≈ 20` swaps.

---

## 7. Gotchas

- **`long` distances.** `10⁵ − 1` flights of `10⁹` reach `~10¹⁴` —
  fifty thousand times `int`. Toolkit trap 3.
- **Do not pack `(dist, state)` into one `long`.** The toolkit's
  packing trick fails here: `10¹⁴` needs 47 bits, the state needs 18,
  and 65 does not fit. Use two parallel arrays. Packing does not
  crash — it silently corrupts the heap order.
- **No boxed heap.** `PriorityQueue<Integer>` with a `dist` comparator
  is trap 7, roughly `10×` slower over `6·10⁵` pushes.
- **One-way cross edges only.** An edge from layer 1 back to layer 0
  hands out a second coupon — a bug that still passes the sample.
- **No recursion here, deliberately.** At `n = 10⁵` any recursive
  shortest-path formulation needs the toolkit's `1 << 26` stack
  thread; Dijkstra's flat loop never goes near the stack.

---

## 8. Interview angle

- **The probe is "what is your state?"** "The city" is the trap; "the
  city and whether the coupon is spent" is the solution. Say `2n`
  states out loud before writing any code.
- **Offer the two-Dijkstra alternative.** Dijkstra from `1`, then
  Dijkstra from `n` on the *reversed* graph, then take
  `min over flights (a,b,c) of dist1[a] + c/2 + distN[b]`. Same
  `O(m log n)`, and it shows you can see the problem two ways.
- **Follow-up: `k` coupons.** Layers `0 … k`, so `(k+1)·n` states. The
  layered view scales; the two-Dijkstra trick does not. That is LC
  787's shape exactly.
- **Follow-up: why not Bellman-Ford?** All weights are positive so it
  is *correct*, at `O(n·m) = 2·10¹⁰` — hopeless. Naming the right
  algorithm for the constraints is the skill being tested.
