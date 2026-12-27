# 21. Planets Cycles

> **CSES 1751** · [Task page](https://cses.fi/problemset/task/1751)
> **Difficulty** ★★★☆☆ · **Pattern** Functional graph, tail depth plus
> cycle length
> **LeetCode cousin** LC 2360 Longest Cycle in a Graph — the same
> one-out-edge decomposition, reporting the longest cycle instead of
> a per-node total
> **Harness** FastIO required

---

## 1. The problem

Every planet has exactly one outgoing teleporter. Starting on a
planet, you keep teleporting until you land on a planet you have
already visited. Report that hop count for every starting planet.

**Input.** First line `n`. Second line `t₁ … tₙ` — each planet's
teleporter destination (`tᵢ = i` is allowed).

**Output.** `n` integers: the hop count for each starting planet.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `tᵢ` | `1 ≤ tᵢ ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
5
2 4 3 1 4

Output
3 3 1 3 4
```

From `1` the walk is `1→2→4→1`: three hops, and the third lands on
the already-seen `1`. Planet `3` teleports to itself, so one hop
repeats immediately. From `5` the walk is `5→4→1→2→4`: one hop to
reach the cycle plus three around it.

---

## 2. What is really being asked

**The answer is always "tail length plus cycle length".** One
out-edge per node means the walk from `v` is forced; it runs down a
tail, enters a cycle, goes all the way around, and the first repeat is
the cycle's entry point. Nothing else can be the first repeat, because
every node before that was seen exactly once.

**So the whole problem is two numbers per node.** `dep[v]`, the hops
until `v` first touches a cycle (`0` if `v` is already on one), and
`clen`, the length of the cycle it falls into. The answer is their
sum, and it is the same `clen` for every node in a tree hanging off
that cycle.

**This is CSES 1160's decomposition with the queries deleted.** Same
rho shape, same iterative walk, but no binary lifting table — you
never need to jump, only to count. Recognising that it is the *easier*
member of the trio saves you from over-engineering it.

---

## 3. Brute force

**The honest first idea: for each start, walk and mark.** Keep a
`seen[]` array, walk until you hit a marked node, count the hops, then
unmark everything and move to the next start.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n² = (2·10⁵)² = 4 × 10¹⁰ hops
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the anti-test is one cycle of length `2·10⁵` — every
one of the `2·10⁵` starts walks the entire cycle, and the work is
identical every time. That repetition is the thing to eliminate.

- `n²` — one full walk per starting planet
- `10⁸` — the toolkit's array-heavy budget per second

**The near-miss: memoise the walk with recursion.** `ans[v] =
ans[t[v]] + 1` is correct *for tail nodes* and the memo makes it
`O(n)`. It still fails twice over: it is wrong on cycle nodes (the
recursion has no base case there, it just spins), and a `2·10⁵`-node
tail overflows the default ~512 kB stack. The cycles must be found
first, explicitly, and the sweep must be iterative.

---

## 4. Optimal approach

Walk each unvisited planet forward on an explicit `path[]` array. When
the walk closes a fresh cycle, stamp every cycle node with the cycle's
length; then unwind the remaining tail, each node taking its
successor's answer plus one.

```
   t = [2, 4, 3, 1, 4]

           ┌───┐  dep 1
           │ 5 │
           └─┬─┘
             ▼
    ┌───┐  ┌───┐  ┌───┐             ┌───┐
    │ 1 │─►│ 2 │─►│ 4 │──┐          │ 3 │──┐
    └───┘  └───┘  └───┘  │          └───┘◄─┘
      ▲                  │          clen = 1
      └──────────────────┘
              clen = 3

    ans[v] = dep[v] + clen(the cycle v falls into)

    ans[1] = 0 + 3 = 3     ans[4] = 0 + 3 = 3
    ans[3] = 0 + 1 = 1     ans[5] = 1 + 3 = 4
```

**Read it as:** cycle nodes pay only the lap; tail nodes pay the climb
down plus the same lap. Both fall out of one rule, `ans[u] =
ans[t[u]] + 1`, applied to tail nodes after the cycle is seeded.

- `dep[v]` — hops from `v` until it first touches a cycle
- `clen` — the length of that cycle
- `path[]` — the explicit stack replacing recursion

**Steps.**

1. Read `t` into an `int[]`.
2. Keep `state[v]` with three values: `0` untouched, `1` on the walk
   currently in progress, `2` finished forever.
3. From each `state = 0` start, push nodes onto `path` and follow `t`
   until you reach a node that is not `0`.
4. If that node has `state = 1`, it is on this very walk, so a new
   cycle just closed. Scan back through `path` to find it; every entry
   from there to the top is the cycle. Give them all `ans = length`
   and truncate `path` to just the tail.
5. Unwind the remaining tail from top to bottom: `ans[u] = ans[t[u]]
   + 1`. If the walk ended on a `state = 2` node instead, its `ans` is
   already final, so the same line works unchanged.
6. Mark the whole walk `state = 2`. Print all `n` answers on one line
   from a single `StringBuilder`.

**Invariant.** Every node is pushed onto `path` exactly once across
the whole run, so the total work is `O(n)` no matter how the tails and
cycles are shaped.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] t = new int[n + 1];
        for (int v = 1; v <= n; v++) t[v] = io.nextInt();

        int[] state = new int[n + 1];   // 0 new, 1 walking, 2 done
        int[] path = new int[n + 1];
        int[] ans = new int[n + 1];

        for (int s = 1; s <= n; s++) {
            if (state[s] != 0) continue;
            int top = 0, v = s;
            while (state[v] == 0) {     // forced walk, no recursion
                state[v] = 1;
                path[top++] = v;
                v = t[v];
            }
            int total = top;
            if (state[v] == 1) {        // closed a brand-new cycle
                int j = top - 1;
                while (path[j] != v) j--;
                int len = top - j;      // cycle = path[j .. top-1]
                for (int i = j; i < top; i++) ans[path[i]] = len;
                top = j;                // what is left is tree tail
            }
            for (int i = top - 1; i >= 0; i--) {
                int u = path[i];
                ans[u] = ans[t[u]] + 1;
            }
            for (int i = 0; i < total; i++) state[path[i]] = 2;
        }

        StringBuilder out = new StringBuilder();
        for (int v = 1; v <= n; v++) {
            if (v > 1) out.append(' ');
            out.append(ans[v]);
        }
        io.println(out);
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
| Walk from every start | `O(n²)` | `O(n)` | `4·10¹⁰` — TLE |
| Recursive memo | `O(n)` | `O(n)` stack | wrong + overflow |
| Iterative decomposition | `O(n)` | `O(n)` | `2·10⁵` — AC |

Each node is pushed to `path` once and read back once; the whole run
is a handful of milliseconds and about 3 MB of `int[]`.

---

## 7. Gotchas

- **Recursion is wrong here twice, not once.** `ans[v] = ans[t[v]] +
  1` has no base case on a cycle — the recursion revisits and either
  spins or returns garbage — and even on a pure tail of `2·10⁵` nodes
  it exhausts the ~512 kB default stack (toolkit trap 5). Seed the
  cycles first, then sweep iteratively. The `1 << 26` stack thread
  fixes only the second half of that problem.
- **Three states, not a boolean `visited`.** You must distinguish "on
  the walk happening right now" from "finished in an earlier walk";
  only the first case means you closed a new cycle. With two states
  the code re-stamps old cycles and corrupts their lengths.
- **Truncate `path` before unwinding the tail.** After stamping the
  cycle, set `top = j`. Forgetting it runs `ans[u] = ans[t[u]] + 1`
  over the cycle nodes too and overwrites the lengths you just wrote.
- **A self-loop `tᵢ = i` is a legal cycle of length 1.** The sample
  contains one. Code that assumes cycles have at least two nodes
  reports `0` for it.
- **Answers fit in `int`.** The largest possible value is `n` (a
  single tail feeding a cycle that together span all planets), so
  `2·10⁵` — no `long` needed, which is the exception rather than the
  rule in this folder.
- **One line of output, one `StringBuilder`.** `2·10⁵` calls to
  `System.out.println` is trap 2 and costs seconds by itself.

---

## 8. Interview angle

- **The probe is whether you see the answer decomposes.** Say "tail
  length plus cycle length, and every node in the same tree shares
  the cycle length" before writing code. That sentence is the whole
  solution; the implementation is bookkeeping.
- **Expect "why can't you just memoise?"** Because the recurrence is
  circular exactly on the cycles — the one place it has no base case.
  Naming *where* a natural DP breaks is a strong signal.
- **Follow-up: find the cycles with Floyd's tortoise and hare
  instead.** It uses `O(1)` extra memory per walk but re-walks nodes,
  so it is worse here; the three-state sweep is `O(n)` total. Being
  able to compare the two is the expected depth.
- **Transfers to** LC 2360 and LC 565 Array Nesting, which is this
  exact problem restricted to permutations — where every node is on a
  cycle and the tails disappear.
