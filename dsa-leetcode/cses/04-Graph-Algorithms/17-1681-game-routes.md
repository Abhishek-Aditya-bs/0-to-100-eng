# 17. Game Routes

> **CSES 1681** · [Task page](https://cses.fi/problemset/task/1681)
> **Difficulty** ★★★☆☆ · **Pattern** DAG path counting, topological DP
> **LeetCode cousin** LC 62 Unique Paths — counting routes through a
> DAG whose nodes happen to be grid cells
> **Harness** FastIO required

---

## 1. The problem

A game has `n` levels joined by `m` one-way teleporters, and the
underlying graph has **no directed cycles**. Count the distinct routes
from level `1` to level `n`, modulo `10⁹ + 7`.

**Input.** First line `n` and `m`. Then `m` lines `a b` — a teleporter
from level `a` to level `b`.

**Output.** One integer: the number of routes, mod `10⁹ + 7`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a,b ≤ n` |
| Structure | guaranteed acyclic |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
4 5
1 2
2 4
1 3
3 4
1 4

Output
3
```

The three routes are `1→2→4`, `1→3→4`, and the direct `1→4`. They are
counted as distinct even though two of them have the same length —
routes are sequences of teleporters, not lengths.

---

## 2. What is really being asked

**This is CSES 1680 with `max` replaced by `+`.** Same DAG, same
topological order, same one-pass DP. Only the combining operator
changes: longest path takes the best predecessor, path counting takes
the sum over all of them.

**The recurrence.** Let `dp[v]` be the number of routes from `1` to
`v`. Then `dp[v] = Σ dp[u]` over every edge `u → v`, with `dp[1] = 1`
for the empty route that starts and ends at level `1`. Acyclicity is
what makes this a finite sum instead of a self-referential mess.

**Unreachable nodes fix themselves here.** In the longest-path twin
you needed an explicit `−1` sentinel, because `0` would have let a
route "start" at an arbitrary indegree-zero node. In the counting
version `0` is the *correct* value for "no route from `1` reaches me",
and a node with `dp[u] = 0` contributes nothing to its successors. One
fewer trap than its sibling — for a real reason, not by luck.

**Σ** is the summation symbol: add the term once for each edge listed.

---

## 3. Brute force

**The honest first idea: DFS from level 1 and increment a counter
every time you arrive at level `n`.** Correct by construction; it is
the definition of the answer typed out as code.

**Cost.** Time `O(number of routes)`, space `O(n)`.

The answer itself can be astronomically large — that is precisely why
the statement asks for it mod `10⁹ + 7`. Chain `k` diamonds and the
count is `2ᵏ`:

```
n = 10⁵ levels ⇒ ~3·10⁴ diamonds ⇒ 2³·¹⁰⁴ routes
Java does ~10⁸ simple ops/s ⇒ never finishes ⇒ TLE (limit 1.00 s)
```

**Read it as:** the modulo in the output format is a tell. Any time a
problem says "print it modulo `10⁹ + 7`", the true answer does not fit
in a `long`, so no algorithm that visits answers one at a time can
work — you must count without enumerating.

- `2³·¹⁰⁴` — routes through a diamond chain of `3k + 1` nodes
- `10⁹ + 7` — a prime, which is why the toolkit's `inv` works (not
  needed here: this problem only ever adds)

**The near-miss.** Memoise the DFS and it becomes `O(n + m)` and
correct — and then dies with `StackOverflowError` on a `10⁵`-node path
graph. Same trap as CSES 1680; same fix, an iterative topological
sweep.

---

## 4. Optimal approach

Kahn's algorithm again: pop nodes in topological order, push each
node's count forward along its outgoing edges. Kahn's is chosen over a
recursive DFS topological sort for the same reason as in 1680 — it is
a `while` loop over an `int[]` queue, so `n = 10⁵` uses zero stack.

```
   dp=1  ┌───┐
         │ 1 │────────────────┐
         └─┬─┘                │  direct edge 1→4
      ┌────┴────┐             │
      ▼         ▼             │
   ┌───┐      ┌───┐           │
   │ 2 │      │ 3 │           │
   └─┬─┘      └─┬─┘           │
  dp=1        dp=1            │
     └────┬─────┘             │
          ▼                   ▼
        ┌─────────────────────────┐
        │  4 :  dp = 1 + 1 + 1 = 3│
        └─────────────────────────┘
          from 2   from 3  from 1
```

**Read it as:** level 4 collects one route through level 2, one
through level 3, and one that skipped both; three arrows in means
three summands.

- `dp[v]` — routes from `1` to `v`, always kept reduced mod `10⁹ + 7`
- `indeg[v]` — edges into `v` not yet consumed; at `0` the node's sum
  is complete and it may be popped

**Steps.**

1. One read pass fills `ea[]`, `eb[]`, the out-degree buckets and the
   indegree counters.
2. Prefix-sum the buckets into a CSR adjacency (`beg[]` + `adj[]`) —
   flat `int[]`, no boxed collections.
3. `dp[1] = 1`, all other `dp[v] = 0`. Seed the queue with every node
   whose indegree is `0`.
4. Pop `u`; for each edge `u → v` do `dp[v] = (dp[v] + dp[u]) % MOD`,
   then `if (--indeg[v] == 0) push v`.
5. Print `dp[n]`.

**Invariant.** When `u` is popped, every edge into `u` has already
been added, so `dp[u]` is the final, complete route count for `u` and
can safely be pushed onward.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        int[] beg = new int[n + 2];
        int[] indeg = new int[n + 1];

        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            beg[a + 1]++;            // bucket count for CSR
            indeg[b]++;
        }
        for (int v = 1; v <= n; v++) beg[v + 1] += beg[v];

        int[] adj = new int[m];
        int[] fill = new int[n + 2];
        System.arraycopy(beg, 0, fill, 0, n + 2);
        for (int i = 0; i < m; i++) adj[fill[ea[i]]++] = eb[i];

        long[] dp = new long[n + 1];
        dp[1] = 1;                   // the empty route at level 1

        int[] q = new int[n];
        int qh = 0, qt = 0;
        for (int v = 1; v <= n; v++)
            if (indeg[v] == 0) q[qt++] = v;

        while (qh < qt) {            // Kahn: a loop, not recursion
            int u = q[qh++];
            long du = dp[u];
            for (int e = beg[u]; e < beg[u + 1]; e++) {
                int v = adj[e];
                dp[v] = (dp[v] + du) % MOD;
                if (--indeg[v] == 0) q[qt++] = v;
            }
        }

        io.println(dp[n]);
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
| Enumerate every route | `O(2ⁿ)` | `O(n)` | never finishes |
| Memoised recursive DFS | `O(n+m)` | `O(n)` stack | StackOverflowError |
| Kahn + additive DP | `O(n+m)` | `O(n+m)` | `3·10⁵` steps — AC |

`n + m = 3·10⁵` array touches, one `%` per edge — a few milliseconds.

---

## 7. Gotchas

- **Take the modulo on every addition, not at the end.** `dp[v]` stays
  below `10⁹`, so `dp[v] + du < 2·10⁹` — which already overflows
  `int`. Either accumulate in `long` (done above) or reduce after each
  `+`. Doing neither is trap 3 in 00-Java-Toolkit.md and gives a
  wrong, often negative, answer.
- **Recursion depth, again.** The anti-test is the path graph
  `1→2→…→10⁵`: a recursive memoised count needs `10⁵` frames against
  a ~512 kB default stack. Use Kahn's loop, or the `1 << 26` stack
  thread from 00-Java-Toolkit.md §4.3. Those are the only options.
- **`dp = 0` is correct here — do not copy 1680's `−1` sentinel.**
  Unreachable levels genuinely have zero routes, and zero propagates
  harmlessly. Porting the longest-path sentinel over produces
  nonsense arithmetic.
- **An unreachable level `n` prints `0`, not `IMPOSSIBLE`.** This
  problem has no special-case output string; its sibling 1680 does.
  Mixing them up is a one-character wrong answer.
- **`n = 1` is legal.** The answer is `1` — the empty route. The code
  above returns it because `dp[1] = 1` is read straight back out.
- **Do not defend against cycles.** The input is promised acyclic, so
  leftover unpopped nodes cannot happen; spending code on it is noise
  under time pressure.

---

## 8. Interview angle

- **The probe is whether you see max and sum as the same DP.** Say it
  explicitly: "this is the longest-path DP with the semiring swapped
  from (max, +1) to (+, ×1)". That sentence signals you understand the
  structure rather than two memorised templates.
- **Expect "why does the modulo tell you enumeration is hopeless?"**
  Because a result that needs reducing does not fit a machine word,
  and you cannot enumerate more items than fit in a `long`. It is a
  free complexity argument handed to you in the output format.
- **Follow-up: count paths of exactly `k` edges.** That is matrix
  exponentiation of the adjacency matrix, `O(n³ log k)` — too slow at
  `n = 10⁵`, which is a good thing to say out loud as you reject it.
- **Transfers to** LC 62 / LC 63 (grid path counting is this DP on an
  implicit DAG) and LC 797, which enumerates what this one counts.
