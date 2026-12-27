# 06. Company Queries I

> **CSES 1687** · [Task page](https://cses.fi/problemset/task/1687)
> **Difficulty** ★★★★☆ · **Pattern** Binary lifting ancestor table
> **LeetCode cousin** Kth Ancestor of a Tree Node (1483)
> **Harness** FastIO required

---

## 1. The problem

A company of `n` employees forms a rooted tree; employee 1 is the
general director. Answer `q` queries of the form `x k`: who is the
employee `k` levels above `x` in the hierarchy? Print `-1` when the
chain runs off the top.

**Input** — line 1 holds `n` and `q`. Line 2 holds `n-1` integers
`e₂ … eₙ`, the direct boss of each employee. Then `q` lines, each a
pair `x k`.

**Output** — `q` lines, one answer per query.

| Quantity | Range |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `eᵢ` (boss of `i`) | `1 ≤ eᵢ ≤ i-1` |
| `x`, `k` | `1 ≤ x ≤ n`, `1 ≤ k ≤ n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input
5 3
1 1 3 3
4 1
4 2
4 3

Output
3
1
-1
```

Employee 4's boss is 3, whose boss is 1, who is the director. So one
level up is 3, two levels up is 1, and three levels up does not exist.

---

## 2. What is really being asked

**Strip the story and this is "jump `k` pointers up a linked list,
`2·10⁵` times, on a list `2·10⁵` long".** Walking the chain is `O(k)`
per query and the worst case is a straight line of `2·10⁵` employees
queried `2·10⁵` times — `4·10¹⁰` pointer hops.

**The fix is the same idea as fast exponentiation.** Precompute
**power-of-two jumps** and assemble any `k` from the set bits of its
binary form: `k = 13 = 1101₂` is a jump of 8, then 4, then 1 — three
hops instead of thirteen. That structure is **binary lifting**, a
sparse table whose rows are "ancestor `2⁰` up", "`2¹` up", "`2²` up".
Build in `O(n log n)`, query in `O(log n)`.

**Note what is absent: any traversal at all.** The parents are given
directly, and the table row `j` depends only on row `j-1`. There is no
DFS, no BFS, no recursion — which is exactly why this problem is the
right place to learn lifting before it gets buried inside an LCA
routine that *does* need a traversal.

---

## 3. Brute force

**The honest first idea.** For each query, follow `par[]` upward `k`
times, stopping early if you hit the root.

**Cost.** Time `O(q · n)` worst case, space `O(n)`.

```
chain of n employees, every query asks k = n
q · k = 2·10⁵ × 2·10⁵ = 4·10¹⁰ pointer hops
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the linear walk is a thousand times over budget on the
chain test, and the chain is always in the CSES test set for a tree
problem.

- `par[v]` — the direct boss of `v`, or `0` for the director

**The obvious-but-wrong fix.** "Precompute every answer" is an
`n × n` table: `4·10¹⁰` ints, ~160 GB — dead on memory before it is
dead on time. Store only the `log n` power-of-two columns instead:
`18 · 2·10⁵` ints, ~14 MB.

---

## 4. Optimal approach

The table, and how a query walks it:

```
 up[j][v] = the 2^j-th ancestor of v     (0 means "no such node")

   up[0][v] = par[v]
   up[j][v] = up[j-1][ up[j-1][v] ]      two half-jumps

        v ──2^(j-1)──► m ──2^(j-1)──► a
        └─────────── 2^j ────────────┘

 query (x, k = 13),  13 = 1101₂ = 8 + 4 + 1

        x ──2^0──► • ──2^2──► • ──2^3──► answer
           bit 0      bit 2      bit 3

   3 array reads instead of 13 pointer hops
```

**Read it as:** a jump of `2ʲ` is two jumps of `2ʲ⁻¹`, so the whole
table is built by squaring the previous row — the exact same recursion
as `power(b, e)` in the toolkit's §6, with "compose the ancestor map"
in place of "multiply".

- `up[j][v]` — row `j`, the `2ʲ`-th ancestor
- node `0` is a sentinel meaning "off the top of the tree"; keeping
  `up[j][0] = 0` makes overshoot absorb itself with no `if`

**Sample trace** on `n = 5`, bosses `1 1 3 3`:

```
 v        1  2  3  4  5
 up[0][v] 0  1  1  3  3      direct boss
 up[1][v] 0  0  0  1  1      boss of boss
 up[2][v] 0  0  0  0  0      four levels up: nobody

 query 4 2  →  2 = 10₂  →  bit 1 set  →  up[1][4] = 1   ✓
 query 4 3  →  3 = 11₂  →  up[0][4]=3, then up[1][3]=0 →  -1 ✓
```

**Read it as:** each set bit of `k` consumes one row of the table, and
once the cursor lands on the sentinel `0` it can never leave it.

**How many rows?** Enough that `2^LOG > n`, since `k ≤ n`:

```
LOG = 32 - Integer.numberOfLeadingZeros(n)

n = 2·10⁵  ⇒  LOG = 18,  2¹⁸ = 262144 > 2·10⁵
memory     =  18 × 2·10⁵ × 4 bytes ≈ 14 MB    (limit 512 MB)
```

**Read it as:** `LOG` is the bit length of `n`, so eighteen rows cover
every legal `k` at the maximum size, and the table is comfortably
inside the memory limit.

**Recursion, or the lack of it.** This solution creates zero stack
frames: `up[0]` is read straight from the input and every later row is
a flat `for` loop over `v`. That matters — the test set includes the
`2·10⁵` chain, which overflows the ~512 kB default JVM stack in a
recursive builder (toolkit §4.3). When the sequel **Company Queries
II** forces you to know `depth[v]`, the guarantee `eᵢ ≤ i-1` still
saves you: bosses have smaller indices, so `depth[v] = depth[par[v]]
+ 1` in one increasing loop. Drop that guarantee and you are back to a
BFS order (files 01-05) or the `1 << 26` thread.

**The algorithm.**

1. Read `par[2..n]`; set `par[1] = 0`.
2. `up[0] = par`. For `j = 1 … LOG-1`, for every `v`:
   `up[j][v] = up[j-1][up[j-1][v]]`.
3. Per query `(x, k)`: for each set bit `j` of `k`, `x = up[j][x]`;
   stop early once `x == 0`.
4. Print `x`, or `-1` when `x == 0`.

**Invariant.** After processing bit `j` of `k`, the cursor holds the
ancestor of the original `x` exactly `(k mod 2^(j+1))` levels up, or
the sentinel `0` if that ancestor does not exist.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();

        // 2^LOG > n >= k, so LOG rows cover every legal jump
        int LOG = 32 - Integer.numberOfLeadingZeros(n);
        int[][] up = new int[LOG][n + 1];

        up[0][1] = 0;                       // 0 = off the top
        for (int v = 2; v <= n; v++) up[0][v] = io.nextInt();

        for (int j = 1; j < LOG; j++) {
            int[] prev = up[j - 1], cur = up[j];
            for (int v = 1; v <= n; v++) {
                cur[v] = prev[prev[v]];     // prev[0] == 0 absorbs
            }
        }

        StringBuilder sb = new StringBuilder(q * 7);
        for (int i = 0; i < q; i++) {
            int x = io.nextInt(), k = io.nextInt();
            for (int j = 0; j < LOG && x != 0; j++) {
                if (((k >> j) & 1) != 0) x = up[j][x];
            }
            sb.append(x == 0 ? -1 : x).append('\n');
        }
        io.print(sb);
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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

        void print(Object o) { sb.append(o); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = q = 2·10⁵ |
|---|---|---|---|
| Walk up `k` times | `O(q·n)` | `O(n)` | ~400 s, TLE |
| Full ancestor table | `O(n²)` | `O(n²)` | ~160 GB, MLE |
| Binary lifting | `O((n+q) log n)` | `O(n log n)` | ~60 ms, AC |

`(n + q)·log n ≈ 4·10⁵ × 18 ≈ 7·10⁶` array reads — two orders of
magnitude inside the limit. The real risk here is I/O, not the
algorithm: `4·10⁵` integers in and `2·10⁵` lines out.

---

## 7. Gotchas

- **Use `0` as the sentinel, not `-1`.** With `up[j][0] = 0` an
  overshoot stays at `0` forever and needs no guard inside the hot
  loop. A `-1` sentinel indexes `up[j][-1]` and throws
  `ArrayIndexOutOfBoundsException` on the very first overshoot.
- **`k` can exceed the depth of `x`, and can be as large as `n`.**
  The bound is `k ≤ n`, not `k ≤ depth`. `LOG` must be sized from `n`,
  and the answer for an overshoot is the literal string `-1`.
- **Build rows in `j`-major order.** `for j { for v { … } }`. Swapping
  the loops reads `up[j-1]` entries that do not exist yet for some
  `v`, and it also destroys cache locality across a `14 MB` table.
- **The early exit `x != 0` is a real speedup**, not tidiness — on
  the chain test most large-`k` queries die within two bits.
- **`Scanner` alone will TLE** on `6·10⁵` input tokens (trap 1), and
  per-line printing on the output (trap 2).
- **`n = 1` is legal:** line 2 is empty, `LOG = 1`, all answers `-1`.

---

## 8. Interview angle

- **The probe is "how do you get from `O(k)` to `O(log k)`?"** The
  sentence to say is "same decomposition as fast exponentiation —
  precompute the power-of-two jumps and read off the set bits of `k`".
  Interviewers want to hear that link, because it is what tells them
  you will recognise lifting in an unfamiliar costume.
- **The follow-up is always LCA** (Company Queries II, CSES 1688).
  Two extra steps: lift the deeper node up to the shallower one's
  depth, then lift both together by the largest `2ʲ` that keeps them
  *different*; the answer is `up[0]` of where they stop. Same table,
  and it needs `depth[]`, which is the traversal this problem avoids.
- **The second follow-up is "now the tree changes."** Binary lifting
  is static. A dynamic tree needs link-cut trees or an Euler tour in a
  BIT — say so rather than trying to patch the table.
- **Transfers to** LeetCode 1483 (Kth Ancestor of a Tree Node, the
  same problem), 236 (LCA of a Binary Tree) and 1650 — plus every
  sparse-table problem, which shares the "double the window each row"
  construction.
