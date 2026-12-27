# 13. Flight Routes

> **CSES 1196** · [Task page](https://cses.fi/problemset/task/1196)
> **Difficulty** ★★★★☆ · **Pattern** k-shortest paths, k-slot Dijkstra
> **LeetCode cousin** Find K Pairs with Smallest Sums (LC 373) — the
> same "keep popping the global heap until k answers fall out"
> **Harness** FastIO required

---

## 1. The problem

You fly from Syrjälä (city `1`) to Metsälä (city `n`) over one-way
flights with prices. Find the prices of the `k` cheapest routes.
Routes may revisit cities, and two different routes with the same
price both count.

**Input.** First line `n`, `m`, `k`. Then `m` lines `a b c` — a flight
from `a` to `b` costing `c`. At least `k` distinct routes exist.

**Output.** `k` integers: the `k` cheapest route prices, ascending.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `k` | `1 ≤ k ≤ 10` |
| `c` | `1 ≤ c ≤ 10⁹` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
4 6 3
1 2 1
1 3 3
2 3 2
2 4 6
3 2 8
3 4 1

Output
4 4 7
```

Two different routes cost `4` — `1→2→3→4` (`1+2+1`) and `1→3→4`
(`3+1`) — and both are listed. The third cheapest is `1→2→4` at `7`.

---

## 2. What is really being asked

**`k ≤ 10` is the entire statement.** Ten is not a variable; it is a
constant chosen so that "remember a few best values per node" is
affordable. Read `k ≤ 10` as permission to make every node `k` times
as expensive.

**Routes may revisit cities, and that *simplifies* the problem.** The
hard version — `k` shortest *loopless* paths — needs Yen's algorithm
and repeated graph surgery. Repeats turn it into `k` shortest *walks*,
which Dijkstra solves once it stops discarding a node after one pop.

**So generalise the invariant, not the algorithm.** Plain Dijkstra
pops each node once and that pop carries the shortest distance. Pop a
node up to `k` times and the `i`-th pop carries the `i`-th shortest
walk. Nothing else changes.

---

## 3. Brute force

**The honest first idea: enumerate routes and sort.** DFS from city
`1`, accumulate prices, collect everything reaching city `n`, sort,
print the first `k`. Obviously correct; time `O(routes)`.

```
simple routes in a dense graph ≈ (n−1)!   (hopeless by n = 20)
with repeats allowed the route count is INFINITE
n = 10⁵  ⇒  the enumeration never terminates at all
```

**Read it as:** with cycles permitted enumeration is not slow, it does
not finish.

- `(n−1)!` — the count of simple routes, the optimistic case

**The serious brute force is Yen's algorithm** for `k` loopless
shortest paths: take the shortest path, force a detour at each of its
nodes, re-run Dijkstra. That is `O(k·n·m log n)`:

```
k · n · m · log₂n = 10 × 10⁵ × 2·10⁵ × 17 ≈ 3.4 × 10¹²
Java ≈ 10⁸ simple ops/s  ⇒  ~9 hours  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the textbook answer to the *harder* question is seven
orders too slow — the signal that "routes may repeat cities" was a
gift, not a detail.

---

## 4. Optimal approach

Give every node `k` slots instead of one. A node stops being
interesting only after it has been popped `k` times.

```
   ordinary Dijkstra          this problem
   ┌───────────────┐          ┌───────────────┐
   │ node v        │          │ node v        │
   │ dist[v]       │          │ d₁ ≤ d₂ ≤ …   │
   │ one slot      │          │ … ≤ d_k       │
   └───────────────┘          └───────────────┘
     pop v once,                pop v up to k times,
     then ignore it             then ignore it
```

**Read it as:** the heap is unchanged; only the "have I seen this node
already?" test becomes "have I seen it `k` times already?".

- `cnt[v]` — how many times `v` has been popped so far
- `d_i` — the `i`-th smallest walk length from city `1` to `v`

**The sample, traced.** Heap entries are `(price, city)`:

```
 pop (0,1)  cnt₁=1  push (1,2) (3,3)
 pop (1,2)  cnt₂=1  push (3,3) (7,4)
 pop (3,3)  cnt₃=1  push (11,2) (4,4)
 pop (3,3)  cnt₃=2  push (11,2) (4,4)
 pop (4,4)  cnt₄=1  →  answer 1 = 4
 pop (4,4)  cnt₄=2  →  answer 2 = 4
 pop (7,4)  cnt₄=3  →  answer 3 = 7    stop, k reached
```

**Read it as:** city `3` is genuinely reached twice at price `3` —
once via city `2`, once directly — and both descendants survive, which
is where the duplicate `4` in the output comes from.

**Steps.**

1. Build a CSR adjacency; push `(0, city 1)`.
2. Pop the cheapest `(d, u)`. If `cnt[u] = k`, drop it.
3. Otherwise `cnt[u]++`. If `u = n`, emit `d` as the next answer.
4. Relax every flight `u → v`, pushing `(d + c, v)` when `cnt[v] < k`.
5. Stop after `k` answers.

**Invariant.** The `i`-th time a node is popped, its key is the `i`-th
smallest price of any walk from city `1` to it. **The heap stays
small** because each node is expanded at most `k` times, capping
pushes at `k·m = 2·10⁶` — one fixed array, no growth.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static long[] hk;          // heap keys   (route prices)
    static int[] hv;           // heap values (cities)
    static int hn = 0;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt(), k = io.nextInt();
        int[] ea = new int[m], eb = new int[m], ec = new int[m];
        int[] st = new int[n + 1];
        for (int i = 0; i < m; i++) {
            ea[i] = io.nextInt() - 1;
            eb[i] = io.nextInt() - 1;
            ec[i] = io.nextInt();
            st[ea[i] + 1]++;
        }
        for (int v = 0; v < n; v++) st[v + 1] += st[v];
        int[] pos = Arrays.copyOf(st, n + 1);
        int[] to = new int[m], w = new int[m];
        for (int i = 0; i < m; i++) {
            int p = pos[ea[i]]++;
            to[p] = eb[i];
            w[p] = ec[i];
        }

        hk = new long[k * m + 5];      // ≤ k expansions per flight
        hv = new int[k * m + 5];
        int[] cnt = new int[n];
        push(0, 0);

        StringBuilder out = new StringBuilder();
        int found = 0;
        while (hn > 0 && found < k) {
            long d = hk[0];
            int u = hv[0];
            pop();
            if (cnt[u] >= k) continue; // u already has k answers
            cnt[u]++;
            if (u == n - 1) {
                if (found > 0) out.append(' ');
                out.append(d);
                if (++found == k) break;
            }
            for (int e = st[u]; e < st[u + 1]; e++) {
                int v = to[e];
                if (cnt[v] < k) push(d + w[e], v);
            }
        }
        io.println(out);
        io.flush();
    }

    static void push(long key, int val) {
        int i = hn++;
        hk[i] = key; hv[i] = val;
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
| Enumerate routes | unbounded | `O(n)` | never terminates |
| Yen's algorithm | `O(k·n·m log n)` | `O(n+m)` | ~9 h — TLE |
| k-slot Dijkstra | `O(k·m log(k·m))` | `O(k·m)` | ~0.3 s — AC |

`k·m = 2·10⁶` heap entries × `log₂(2·10⁶) ≈ 21` sift steps.

---

## 7. Gotchas

- **`long` prices.** A cheap walk can still stack `10⁵` flights of
  `10⁹`, so prices reach `~10¹⁴`. Toolkit trap 3. Packing
  `(price, city)` into one `long` fails: 47 bits plus 17 plus the sign
  bit does not fit — use two parallel arrays, as here.
- **Keep expanding city `n`.** A cheap route may pass *through*
  Metsälä and come back, so record the answer and still relax the
  out-edges; only the `found == k` break may skip that.
- **Size the heap array exactly.** `k·m + 5` is provable because a
  node is expanded at most `k` times. A smaller guess throws
  `ArrayIndexOutOfBoundsException`, it does not quietly misanswer.
- **`cnt[v] < k` before pushing** is not an optimisation — it is what
  keeps that `k·m` bound honest.
- **Output is one line, space separated:** `4 4 7`, not three lines.
- **No recursion anywhere.** At `n = 10⁵` the DFS brute force would
  also need the toolkit's `1 << 26` stack thread; the heap loop is
  flat and immune.

---

## 8. Interview angle

- **The probe is "what changes in Dijkstra?"** One line: the visited
  flag becomes a counter. It tests whether you know *why* Dijkstra
  marks nodes done, not just that it does.
- **Expect "paths or walks?"** Walks. If they then want loopless
  paths, name Yen's algorithm and price it at one Dijkstra per
  deviation node — knowing the boundary is the point.
- **Follow-up: large `k`.** At `k = 10⁵` the `k·m` heap stops fitting
  and Eppstein's algorithm (`O(m + n log n + k)` via a persistent heap
  of sidetrack edges) is the real answer.
- **Transfers to** LC 373 and LC 378 — both are "pop a global heap
  until `k` answers emerge", with the graph replaced by a grid.
