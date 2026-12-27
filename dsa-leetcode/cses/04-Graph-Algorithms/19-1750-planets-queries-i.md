# 19. Planets Queries I

> **CSES 1750** · [Task page](https://cses.fi/problemset/task/1750)
> **Difficulty** ★★★☆☆ · **Pattern** Binary lifting on a functional
> graph
> **LeetCode cousin** LC 1483 Kth Ancestor of a Tree Node — the same
> jump table, on a tree instead of a successor graph
> **Harness** FastIO required

---

## 1. The problem

Every planet has exactly one outgoing teleporter. Answer `q` queries:
starting at planet `x` and taking `k` teleporters, where do you end up?

**Input.** First line `n` and `q`. Second line `t₁ … tₙ` — the
destination of each planet's teleporter (`tᵢ = i` is allowed). Then
`q` lines `x k`.

**Output.** One planet number per query, in order.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `tᵢ` | `1 ≤ tᵢ ≤ n` |
| `k` | `0 ≤ k ≤ 10⁹` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
4 3
2 1 1 4
1 2
3 4
4 1

Output
1
2
4
```

From `1`, two hops go `1→2→1`. From `3`, four hops go `3→1→2→1→2`.
Planet `4` teleports to itself, so any number of hops leaves you on
`4`.

---

## 2. What is really being asked

**"Exactly one outgoing edge per node" is the whole statement.** That
structure has a name — a *functional graph*, or successor graph —
and it makes "where am I after `k` steps" a well-defined function
`succ^k(x)` rather than a search. There is nothing to explore and
nothing to minimise, so BFS, Dijkstra and friends are all the wrong
shelf.

**The real obstacle is `k` up to 10⁹, not the graph.** You are asked
to apply a function a billion times, `2·10⁵` separate times. The only
way out is to precompute the function's *powers* instead of its steps.

**Binary lifting is repeated squaring for functions.** The same idea
as the toolkit's `power(b, e, m)`: `succ^13 = succ^8 ∘ succ^4 ∘
succ^1`, because `13 = 1101₂`. Precompute `succ^(2^j)` for every `j`
and each query costs 30 array lookups instead of a billion.

**∘** is function composition — apply the right one, then the left.

---

## 3. Brute force

**The honest first idea: just walk.** For each query, follow the
teleporter `k` times and print where you stop. Five lines, obviously
correct.

**Cost.** Time `O(q · k)`, space `O(n)`.

```
q · k = 2·10⁵ × 10⁹ = 2 × 10¹⁴ hops
Java does ~10⁸ simple ops/s  ⇒  ~2·10⁶ s ≈ 23 days  ⇒  TLE
budget at 1.00 s is ~10⁸  ⇒  need ~10⁶× fewer operations
```

**Read it as:** a single query can already exceed the whole time
budget by `10×`, so the fix cannot be a constant-factor one — the
per-query cost has to drop from linear in `k` to logarithmic.

- `q · k` — one hop per teleporter per query
- `10⁸` — the toolkit's array-heavy operations-per-second budget

**The tempting half-fix.** Detect that you are in a cycle and take
`k mod cycleLen`. That does work, but only after you have found which
cycle `x` feeds into and how long its tail is — real bookkeeping, and
still `O(n)` per query unless you precompute it for every node. Binary
lifting gets the same answer with a table you can write from memory.

---

## 4. Optimal approach

Build a jump table `up[j][v]` = the planet reached from `v` after
exactly `2ʲ` teleporters, then answer each query by consuming the set
bits of `k`.

```
  t = [2, 1, 1, 4]        a functional graph is always
                          "tails flowing into cycles" (a rho)

     ┌───┐     ┌───┐               ┌───┐
     │ 3 │────►│ 1 │◄────┐         │ 4 │──┐
     └───┘     └─┬─┘     │         └───┘◄─┘
      tail       ▼       │          self-loop = cycle of 1
               ┌───┐     │
               │ 2 │─────┘
               └───┘     cycle of length 2

  up[0][v] = t[v]                       1  step
  up[1][v] = up[0][up[0][v]]            2  steps
  up[j][v] = up[j-1][up[j-1][v]]        2ʲ steps

  k = 13 = 1101₂ = 8 + 4 + 1
  x ──2⁰──► · ──2²──► · ──2³──► answer   (3 jumps, not 13)
```

**Read it as:** doubling the jump length costs one extra row of the
table, so 30 rows cover every `k` up to `10⁹`; a query then spends one
lookup per set bit of `k`.

- `up[j][v]` — the `2ʲ`-th successor of `v`
- `1101₂` — binary for 13; subscript 2 means base two
- `30` — because `2³⁰ = 1.07·10⁹ > 10⁹`, the maximum `k`

**Steps.**

1. Read `t` straight into `up[0]` — no separate array needed.
2. For `j = 1 … 29`, fill `up[j][v] = up[j−1][up[j−1][v]]` for every
   `v`. Two nested loops, `30 n = 6·10⁶` writes, no recursion anywhere.
3. Per query, loop over the bits of `k` from low to high; when bit `b`
   is set, do `x = up[b][x]`.
4. Append each answer to one `StringBuilder`; flush once at the end.

**Invariant.** After row `j` is filled, `up[j][v]` is exactly the
planet reached from `v` in `2ʲ` teleports — which holds because two
jumps of `2ʲ⁻¹` compose into one jump of `2ʲ`, and the graph is
deterministic so composition is unambiguous.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        final int LOG = 30;          // 2^30 = 1.07e9 > max k = 1e9

        int[][] up = new int[LOG][n + 1];
        for (int v = 1; v <= n; v++) up[0][v] = io.nextInt();

        for (int j = 1; j < LOG; j++) {
            int[] prev = up[j - 1], cur = up[j];
            for (int v = 1; v <= n; v++) cur[v] = prev[prev[v]];
        }

        while (q-- > 0) {
            int x = io.nextInt(), k = io.nextInt();
            for (int b = 0; k != 0; b++, k >>= 1)
                if ((k & 1) != 0) x = up[b][x];
            io.println(x);           // buffered, not printed yet
        }
        io.flush();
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Walk `k` steps per query | `O(q·k)` | `O(n)` | `2·10¹⁴` — TLE |
| Binary lifting | `O((n+q) log k)` | `O(n log k)` | `1.2·10⁷` — AC |

Build `30 n = 6·10⁶` writes, queries `30 q = 6·10⁶` lookups, and
`30 × 2·10⁵ × 4 B = 24 MB` for the table — comfortable in 512 MB.

---

## 7. Gotchas

- **`LOG = 30`, not 20 and not 31.** `k ≤ 10⁹` and `2³⁰ ≈ 1.07·10⁹`,
  so rows `0 … 29` are exactly enough. `LOG = 20` silently truncates
  large `k`; `LOG = 32` wastes 1.6 MB and, if you also switch the
  shift loop to `k >> 31`, drags the sign bit in.
- **`k = 0` is a legal query.** The answer is `x` itself. The loop
  above handles it because `k != 0` fails immediately — but a
  `do { } while` or a fixed `for (b = 0; b < LOG; b++)` with a
  `k -= 1 << b` style body will not.
- **`println` in a loop is trap 2.** `2·10⁵` calls to
  `System.out.println` costs seconds on CSES. Everything goes into
  one `StringBuilder` and one `flush`.
- **No recursion appears anywhere, deliberately.** The table build is
  two `for` loops. If you instead try a recursive "walk to the cycle"
  decomposition, `n = 2·10⁵` on a single long tail overflows the
  ~512 kB default stack — toolkit trap 5.
- **Read the successors directly into `up[0]`.** Allocating a
  separate `t[]` and copying is 800 kB and one more thing to get
  wrong; `up[0]` *is* `t`.
- **Index 0 is unused but must be safe.** `up[j][0] = 0` for every
  `j`, so the composition `prev[prev[v]]` never reads out of bounds
  even before any real value lands there.

---

## 8. Interview angle

- **The probe is whether you recognise a functional graph.** Say
  "out-degree exactly one, so the graph is a forest of trees hanging
  off disjoint cycles" — that single sentence unlocks this problem,
  CSES 1160 and CSES 1751, all three of which sit right after it.
- **Expect "why not just take `k mod cycle length`?"** It works, but
  only after locating `x`'s cycle and tail length. Offer it as the
  `O(n + q)` alternative and say the trade is more bookkeeping for
  less memory — a real engineering answer, not a dodge.
- **Follow-up: what if the teleporters could change?** Binary lifting
  dies on updates (one edge change dirties a whole column). That is
  the doorway to link-cut trees or sqrt rebuilding; naming the
  limitation is the expected answer.
- **Transfers to** LC 1483 (`getKthAncestor` is this exact table) and
  to LCA-by-binary-lifting, which is the same array with a
  "stop before they meet" descent on top.
