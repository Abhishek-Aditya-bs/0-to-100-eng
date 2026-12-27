# 08. Hotel Queries

> **CSES 1143** · [Task page](https://cses.fi/problemset/task/1143)
> **Difficulty** ★★★☆☆ · **Pattern** Segment tree descent on max
> **LeetCode cousin** Booking Concert Tickets in Groups (LC 2286) —
> the same "walk down a max-tree to the leftmost slot that fits"
> **Harness** FastIO required

---

## 1. The problem

`n` hotels in a row; hotel `i` has `hᵢ` free rooms. `m` groups arrive
in order; group `j` needs `rⱼ` rooms and must stay in one hotel. Each
group goes to the **first** hotel — smallest index — with at least `rⱼ`
free rooms, which then loses `rⱼ` rooms. If none fits, it gets nothing.

**Input.** Line 1: `n` and `m`. Line 2: `n` integers `h₁ … hₙ`.
Line 3: `m` integers `r₁ … rₘ`.

**Output.** For each group, the index of the hotel it was assigned, or
`0` if no hotel could take it.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n, m` | `1 ≤ n, m ≤ 2·10⁵` |
| `hᵢ` | `1 ≤ hᵢ ≤ 10⁹` |
| `rⱼ` | `1 ≤ rⱼ ≤ 10⁹` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
8 5
3 2 4 1 5 5 2 6
4 4 7 1 1

Output
3 5 0 1 1
```

Group 1 needs 4 → hotel 3 has exactly 4, emptied. Group 2 needs 4 →
hotel 3 is 0 now, hotel 5 has 5, drops to 1. Group 3 needs 7 but the
biggest left holds 6 → `0`. Groups 4 and 5 need 1 each, both housed in
hotel 1 (3 rooms, then 2).

---

## 2. What is really being asked

**Strip the story: this is "leftmost index whose value is ≥ x", with
point updates.** The hotels and tourists are decoration. The array is
`h`, the query is a *search* not a *sum*, and the array mutates between
queries. The words that pick the structure are **"first"** (the answer
is a position, so order matters) and **"decrease"** (dynamic, so no
precomputed static structure survives).

**Why the cheaper structures all fail here.**

| Structure | Why it dies |
|---|---|
| Prefix sums | Answers sums, not "first ≥ x"; static |
| Sparse table | `O(1)` range max but **immutable** |
| Fenwick / BIT | Prefix max works only if values never drop |
| Sorted multiset | Loses the index order that "first" needs |

The Fenwick row is the one worth saying out loud. A BIT *can* hold
prefix maxima, because `max` is idempotent — but only under updates
that **raise** a value. A decrease invalidates every BIT cell that
absorbed the old maximum, and a BIT has no children to recompute from.
A segment tree does. That is the whole reason we pay for one.

**The descent is the second half of the trick.** Do not run `O(log n)`
range-max queries inside a binary search — that is `O(log² n)` when one
root-to-leaf walk gives `O(log n)`.

---

## 3. Brute force

**The honest first idea.** For each group, scan hotels left to right,
take the first with `hᵢ ≥ rⱼ`, subtract, print the index.

```java
for (int i = 0; i < n; i++)
    if (h[i] >= r) { h[i] -= r; ans = i + 1; break; }
```

**Cost.** Time `O(n·m)`, space `O(n)`.

```
n = m = 2·10⁵  ⇒  n·m = 4·10¹⁰ array reads
Java ≈ 10⁸ simple ops/s  ⇒  ≈ 400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the adversarial test is "every group needs more rooms
than any early hotel has", which drives the inner loop to the far end
every time, so `4·10¹⁰` is the real cost, not a pessimistic one.

- `n·m` — one full scan per group, no early exit on the bad test

**The almost-good middle step.** Max segment tree plus binary search on
the answer: for a prefix `[1..mid]`, ask "is its max ≥ r?". That is
`O(log² n)` per group, ≈ `5.8·10⁷` — it passes, but it is the answer of
someone who has not seen the descent. Mention it, then beat it.

---

## 4. Optimal approach

Build an **iterative max segment tree** over a padded array of size
`N`, the smallest power of two `≥ n`. Node `1` is the root, node `v`
has children `2v` and `2v+1`, and hotel `i` lives at leaf `N + i - 1`.
Padding leaves hold `0`, which can never satisfy `r ≥ 1`.

For the sample `h = [3, 2, 4, 1, 5, 5, 2, 6]` (`n = N = 8`):

```
                    [1] 6
            ┌─────────┴─────────┐
         [2] 4                [3] 6
      ┌────┴────┐          ┌────┴────┐
   [4] 3     [5] 4      [6] 5     [7] 6
   ┌──┴──┐   ┌──┴──┐    ┌──┴──┐   ┌──┴──┐
 [8]   [9] [10]  [11] [12] [13] [14] [15]
  3     2    4     1    5    5    2    6
 h1    h2   h3    h4   h5   h6   h7   h8
```

**Read it as:** every internal node stores the maximum of the leaves
beneath it, so node `1` answers "does *any* hotel fit?" in one read.

- `[v]` — the array slot, not a hotel number
- leaf slot `N + i - 1` ↔ hotel `i`; inverse `i = v - N + 1`

**The descent, traced for `r = 4`.** From the root, always prefer the
left child when it can serve the group:

```
v=1  mx=6      left child [2]=4 ≥ 4  → go LEFT
v=2  mx=4      left child [4]=3 < 4  → go RIGHT
v=5  mx=4      left child [10]=4 ≥ 4 → go LEFT
v=10 leaf      hotel = 10 - 8 + 1 = 3      answer 3
```

**Read it as:** one comparison per node decides the direction, so the
walk touches `log₂N ≈ 18` nodes, never more.

- `mx` — the maximum stored at that node
- going left is *always* correct when the left child fits: the leftmost
  qualifying leaf of the subtree is then certainly inside it

**The steps.**

1. Pad `n` up to `N`, a power of two. Fill leaves, build parents
   bottom-up: `tree[v] = max(tree[2v], tree[2v+1])`.
2. For a group needing `r`: if `tree[1] < r`, print `0` — the root is
   the global max, so nothing fits.
3. Otherwise descend: at `v`, go to `2v` if `tree[2v] ≥ r`, else to
   `2v+1`. The step-2 guard makes one of the two true.
4. At the leaf print `v - N + 1`, do `tree[v] -= r`, then walk the
   parent chain `v>>1, v>>2, …` recomputing each `max`.

**Invariant.** `tree[v]` equals the maximum free-room count over `v`'s
leaves, so `tree[2v] ≥ r` says exactly "the leftmost hotel that fits
lies in the left half".

---

## 5. Java solution

**Index convention.** Hotels are **1-indexed** in the statement. The
tree array is 0-indexed storage with the root at slot `1`; hotel `i`
lives at leaf `N + i - 1`, so the printed answer is `v - N + 1`. No
0-indexed hotel number appears anywhere — mixing the two conventions
is the biggest bug source in this whole section.

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();

        int N = 1;
        while (N < n) N <<= 1;        // pad to a power of two
        int[] tree = new int[2 * N];  // padding leaves stay 0
        for (int i = 0; i < n; i++) tree[N + i] = io.nextInt();
        for (int v = N - 1; v >= 1; v--)
            tree[v] = Math.max(tree[2 * v], tree[2 * v + 1]);

        for (int j = 0; j < m; j++) {
            int r = io.nextInt();
            if (tree[1] < r) {        // global max too small
                io.print("0 ");
                continue;
            }
            int v = 1;
            while (v < N)             // descend, left child wins ties
                v = tree[2 * v] >= r ? 2 * v : 2 * v + 1;
            io.print((v - N + 1) + " ");
            tree[v] -= r;
            for (int u = v >> 1; u >= 1; u >>= 1)
                tree[u] = Math.max(tree[2 * u], tree[2 * u + 1]);
        }
        io.println();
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

        void print(Object o)   { sb.append(o); }
        void println()         { sb.append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Linear scan per group | `O(n·m)` | `O(n)` | 400 s — TLE |
| Binary search + range max | `O(m log² n)` | `O(n)` | ~0.5 s — passes, sloppy |
| **Tree descent** | `O((n + m) log n)` | `O(n)` | ~0.1 s — comfortable |

`(n + m) log n ≈ 4·10⁵ · 18 ≈ 7·10⁶` node visits. The submission is
dominated by reading `4·10⁵` integers, which is exactly why the
harness matters more than the algorithm here.

---

## 7. Gotchas

- **`int` is enough, deliberately.** `hᵢ ≤ 10⁹` and updates only
  subtract, so nothing exceeds `10⁹ < 2.1·10⁹`. Notice *why* it is
  safe rather than reflexively reaching for `long`.
- **Pad with `0`, not `Integer.MIN_VALUE`.** Since `r ≥ 1`, a `0` leaf
  can never pass `tree[2v] ≥ r`, so padding is unreachable for free.
- **`n = 1` is a real edge case.** Then `N = 1`, the root *is* the
  leaf, and both the build loop and the descent loop run zero times.
  Hand-rolled trees that index `tree[2]` unconditionally crash here.
- **Ties go left:** `tree[2v] >= r`, not `>`. With `>` you skip a hotel
  that fits exactly and print the wrong index.
- **One `StringBuilder`, one flush.** `2·10⁵` `println` calls is Trap 2
  from the toolkit and turns a 0.1 s run into a TLE.

---

## 8. Interview angle

- **The probe is "can you drop the second log?"** Almost everyone
  reaches binary-search-over-range-max. The follow-up is "your binary
  search re-walks the tree `log n` times — can one walk find it?"
  Saying *descent* unprompted is the signal they want.
- **Expect "now the leftmost hotel with `r` rooms *after* position
  `p`".** Same descent restricted to a suffix: decompose `[p, n]` into
  canonical nodes left to right and descend into the first whose max is
  `≥ r`. Still `O(log n)`.
- **Then "what if rooms could also be added?"** Nothing changes — and
  that is exactly the boundary where a Fenwick-on-max answer breaks.
  Naming that boundary is worth more than the code.
- **Transfers to LC 2286** almost verbatim: `gather` is this max
  descent, `scatter` adds a sum tree over the same nodes.
