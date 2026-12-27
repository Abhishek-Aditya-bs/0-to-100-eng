# 16. Water Containers Moves

> **CSES 3213** · [Task page](https://cses.fi/problemset/task/3213)
> **Difficulty** ★★★☆☆ · **Pattern** Dijkstra over jug states
> **LeetCode cousin** Water and Jug Problem (365)
> **Harness** BufferedReader is fine — three integers in, a list out

---

## 1. The problem

Two containers: A holds `a` units, B holds `b`. Both start empty. A
move is one of `FILL A`, `FILL B`, `EMPTY A`, `EMPTY B`, `MOVE A B`,
`MOVE B A`; every move must shift **at least one unit**, and a `MOVE`
must run until the source is empty or the target is full. Reach a
state where **container A holds exactly `x`** units while moving the
least total water.

**Input** — one line: `a b x`.

**Output** — `-1` if impossible. Otherwise a line `n m` (number of
moves, total water moved), then the `n` moves, one per line.

| Quantity | Bound |
|---|---|
| `a, b, x` | `1 ≤ a, b, x ≤ 1000` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input      Output
5 3 4      6 19
           FILL A
           MOVE A B
           EMPTY B
           MOVE A B
           FILL A
           MOVE A B
```

Trace the water: `5 + 3 + 3 + 2 + 5 + 1 = 19`, and the states run
`(0,0) → (5,0) → (2,3) → (2,0) → (0,2) → (5,2) → (4,3)`. A holds 4.

---

## 2. What is really being asked

**Classify it first: this is a shortest-path problem, not a puzzle.**
The story is the classic water-jug riddle, but the machinery it needs
lives in [04 — Graph Algorithms]. A *state* is the pair `(A, B)` of
current amounts; a *move* is a directed edge; the *weight* of that edge
is the water it shifts. "Fewest units moved" is then literally
`shortest path from (0,0)`.

**The one detail that decides the algorithm: the weights are not
equal.** `FILL A` from empty costs `a`; `MOVE A B` with B nearly full
may cost 1. So BFS — which minimises the *number* of edges — answers a
different question. You need Dijkstra.

**The one observation that makes it cheap.** Look at what each move
leaves behind. `FILL` makes a container full. `EMPTY` makes one empty.
`MOVE` runs until the source empties or the target fills. So **after
every move, at least one of `A = 0`, `A = a`, `B = 0`, `B = b` holds.**
The reachable states are only the *border* of the `(a+1) × (b+1)`
grid: about `2(a+b)` of them, not `a·b`.

**Feasibility, for free.** Since every reachable amount is built from
adding and removing whole `a`s and `b`s, every reachable `A` is a
multiple of `g = gcd(a, b)`. That is the entire content of the next
problem, [17 — Water Containers Queries](17-3214-water-containers-queries.md);
here Dijkstra discovers it without being told.

---

## 3. Brute force

**The honest first idea.** Depth-first search over move sequences with
a visited set on `(A, B)`, tracking the best total water found.

**Cost.** Time `O(6^k)` for depth `k`, space `O(k)`.

```
branching 6, useful depths reach k ≈ 2000 on a = 1000, b = 999
6²⁰⁰⁰ is not a number you evaluate — you just stop
```

**Read it as:** only the *state* matters, never the history that
produced it — which is the licence to memoise on `(A, B)` and turn a
sequence search into a graph search.

**The upgrade that is subtly wrong, and this is the trap.** Once you
see the state graph, BFS is the reflex — and BFS is *wrong here*,
because it minimises the move count. The two objectives genuinely
disagree. Smallest example, `a = 5, b = 1, x = 3`:

```
fewest moves (4 moves, 8 units)      least water (6 moves, 6 units)
   FILL A      +5   (5,0)               FILL B     +1   (0,1)
   MOVE A B    +1   (4,1)               MOVE B A   +1   (1,0)
   EMPTY B     +1   (4,0)               FILL B     +1   (1,1)
   MOVE A B    +1   (3,1)               MOVE B A   +1   (2,0)
                                        FILL B     +1   (2,1)
   total 8 units                        MOVE B A   +1   (3,0)
                                        total 6 units
```

**Read it as:** the short path pays 5 units once to fill A; the long
path drips 1 unit at a time and pays 6. Fewest moves is not fewest
water — BFS earns WA, not TLE, which is a far slower bug to find.

---

## 4. Optimal approach

Draw the state space for `a = 5, b = 3` and mark what a move can ever
produce:

```
   B
   3 │ ●   ●   ●   ●   ●   ●      ● = reachable (grid border)
   2 │ ●   ·   ·   ·   ·   ●      · = no move can ever land here
   1 │ ●   ·   ·   ·   ·   ●
   0 │ ●   ●   ●   ●   ●   ●
     └────────────────────────► A
       0   1   2   3   4   5
```

**Read it as:** every move ends with A empty, A full, B empty or B
full, so the interior of the rectangle is dead weight. The live state
count is `2(a+1) + 2(b+1) − 4 ≈ 2(a+b)`, about 4000 at the limits.

- `(A, B)` — current contents of the two containers
- the border — the union of the four lines `A=0, A=a, B=0, B=b`

**The six edges out of `(A, B)`**, with the exact cost of each:

```
   FILL A     A < a      cost a − A        → (a, B)
   FILL B     B < b      cost b − B        → (A, b)
   EMPTY A    A > 0      cost A            → (0, B)
   EMPTY B    B > 0      cost B            → (A, 0)
   MOVE A B   d > 0      cost d = min(A, b−B)  → (A−d, B+d)
   MOVE B A   d > 0      cost d = min(B, a−A)  → (A+d, B−d)
```

Every guard is the same rule — a move must shift at least one unit —
so every edge weight is `≥ 1`. That matters twice: Dijkstra is valid
(no negative weights) and no shortest path can contain a cycle.

**The algorithm, in steps.**

1. Number states `s = A·(b+1) + B`. Since `(a+1)(b+1) ≤ 1002001` and
   `2²⁰ = 1048576`, a state id fits in 20 bits.
2. Dijkstra from `s = 0` with `dist[s]` = least water to reach `s`.
   Push packed `long`s, `(dist << 20) | s`, into a hand-rolled binary
   heap — no boxing (trap 7 of 00-Java-Toolkit.md).
3. Record `par[s]` and `op[s]` on every improvement, so the move list
   can be replayed backwards at the end.
4. The goal is *any* state with `A = x`, so scan `dist[x·(b+1) + B]`
   over `B = 0 … b` and take the smallest.
5. Unreachable, or `x > a` ⇒ print `-1`.

**Worked trace of the sample's optimum**, `a = 5, b = 3, x = 4`:

| move | state | cost | running |
|---|---|---|---|
| FILL A | (5,0) | 5 | 5 |
| MOVE A B | (2,3) | 3 | 8 |
| EMPTY B | (2,0) | 3 | 11 |
| MOVE A B | (0,2) | 2 | 13 |
| FILL A | (5,2) | 5 | 18 |
| MOVE A B | (4,3) | 1 | **19** |

**Invariant.** When Dijkstra pops a state, `dist` for that state is the
minimum total water over every legal move sequence reaching it — the
standard Dijkstra invariant, valid because every edge weight is `≥ 1`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final String[] OP = {
        "FILL A", "FILL B", "EMPTY A", "EMPTY B",
        "MOVE A B", "MOVE B A"
    };

    static long[] heap = new long[1 << 12];
    static int hs = 0;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int a = io.nextInt(), b = io.nextInt(), x = io.nextInt();
        int w = b + 1, tot = (a + 1) * w;     // state = A * w + B

        int[] dist = new int[tot];
        int[] par = new int[tot];
        byte[] op = new byte[tot];
        Arrays.fill(dist, Integer.MAX_VALUE);
        dist[0] = 0;
        par[0] = -1;
        push(0L);

        while (hs > 0) {
            long e = pop();
            int s = (int) (e & 0xFFFFF);
            int d = (int) (e >>> 20);
            if (d > dist[s]) continue;        // stale heap entry
            int ca = s / w, cb = s % w;
            for (int k = 0; k < 6; k++) {
                int na = ca, nb = cb, c;
                if (k == 0)      { c = a - ca; na = a; }
                else if (k == 1) { c = b - cb; nb = b; }
                else if (k == 2) { c = ca; na = 0; }
                else if (k == 3) { c = cb; nb = 0; }
                else if (k == 4) {
                    c = Math.min(ca, b - cb);
                    na = ca - c; nb = cb + c;
                } else {
                    c = Math.min(cb, a - ca);
                    na = ca + c; nb = cb - c;
                }
                if (c <= 0) continue;         // moves shift >= 1 unit
                int ns = na * w + nb;
                if (d + c < dist[ns]) {
                    dist[ns] = d + c;
                    par[ns] = s;
                    op[ns] = (byte) k;
                    push(((long) (d + c) << 20) | ns);
                }
            }
        }

        int best = -1, bd = Integer.MAX_VALUE;
        if (x <= a) {                         // B is free at the end
            for (int cb = 0; cb <= b; cb++) {
                int s = x * w + cb;
                if (dist[s] < bd) { bd = dist[s]; best = s; }
            }
        }
        if (best < 0 || bd == Integer.MAX_VALUE) {
            io.println(-1);
            io.flush();
            return;
        }
        int cnt = 0;
        for (int s = best; par[s] >= 0; s = par[s]) cnt++;
        String[] seq = new String[cnt];
        int i = cnt;
        for (int s = best; par[s] >= 0; s = par[s]) {
            seq[--i] = OP[op[s]];             // parents run backwards
        }
        io.println(cnt + " " + bd);
        StringBuilder sb = new StringBuilder();
        for (String t : seq) sb.append(t).append('\n');
        io.print(sb);
        io.flush();
    }

    static void push(long v) {
        if (hs == heap.length) heap = Arrays.copyOf(heap, hs << 1);
        int i = hs++;
        heap[i] = v;
        while (i > 0) {
            int p = (i - 1) >> 1;
            if (heap[p] <= heap[i]) break;
            long t = heap[p]; heap[p] = heap[i]; heap[i] = t;
            i = p;
        }
    }

    static long pop() {
        long top = heap[0];
        heap[0] = heap[--hs];
        int i = 0;
        while (true) {
            int l = 2 * i + 1, r = l + 1, m = i;
            if (l < hs && heap[l] < heap[m]) m = l;
            if (r < hs && heap[r] < heap[m]) m = r;
            if (m == i) break;
            long t = heap[m]; heap[m] = heap[i]; heap[i] = t;
            i = m;
        }
        return top;
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

`V = (a+1)(b+1) ≤ 1.002·10⁶` allocated states, but only `O(a+b)` of
them are ever pushed. `E = 6V`.

| Approach | Time | Space | Verdict at a=b=1000 |
|---|---|---|---|
| DFS over sequences | `O(6^k)` | `O(k)` | never terminates |
| BFS over states | `O(V)` | `O(V)` | fast but **wrong answer** |
| Dijkstra over states | `O((a+b) log(a+b))` | `O(ab)` | ~0.05 s, AC |

Space is the honest `O(ab)`: `dist`, `par` and `op` are indexed by the
full grid — 9 MB, well inside 512 MB. Indexing only the border cuts it
to `O(a+b)` at the cost of a messier map.

---

## 7. Gotchas

- **BFS is the wrong algorithm and it fails silently.** It minimises
  moves, not water; `5 1 3` returns 8 instead of 6. Wrong answer, not
  TLE.
- **Guard every move with "shifts at least one unit".** Without the
  `c <= 0` check you get zero-weight self-loops — `FILL A` on a full
  A — and the printed move list contains no-ops the checker rejects.
- **The goal leaves B free.** Requiring `B = 0` at the end loses valid
  optima; the sample itself finishes at `(4, 3)`.
- **`x` may exceed `a`.** The bound is `x ≤ 1000` independently of
  `a`, so `x > a` is a legal input and must print `-1`.
- **Parent pointers run backwards.** Walk them once to count the
  moves, then again to fill an array from the end; appending as you
  walk prints the solution reversed.
- **The first output line is `n m`, moves then water.** Swapping them
  is an easy WA on a problem you have otherwise solved. Pack heap
  entries as `(dist << 20) | state` rather than boxing — the 20-bit
  headroom is exactly what `1002001 < 2²⁰` buys you (trap 7).

---

## 8. Interview angle

- **The probe is "is this a graph?"** A puzzle with a bounded
  configuration, a fixed move set and a target configuration is a
  shortest-path problem, and saying so in the first thirty seconds is
  the entire signal. The follow-up question is always about the cost
  model: uniform ⇒ BFS, non-negative weights ⇒ Dijkstra, weights in
  `{0,1}` ⇒ deque BFS.
- **The state-space shrink is the second signal.** "After any move a
  container is full or empty" cuts `ab` states to `a + b`. Interviewers
  love this because it is a proof about the *moves*, not a trick about
  the data structure.
- **The follow-up is the scaled version**: `a, b, x ≤ 10⁹`, feasibility
  only. Search is impossible; the answer is `x ≤ a` and
  `gcd(a, b) | x` — that is CSES 3214, the next file.
- **Transfers to** LeetCode 365 (Water and Jug Problem — the
  feasibility half), 752 (Open the Lock — BFS over a configuration
  space), 787 (Cheapest Flights Within K Stops — the same "the cost
  model decides the algorithm" lesson).
