# 17. Distinct Values Queries

> **CSES 1734** · [Task page](https://cses.fi/problemset/task/1734)
> **Difficulty** ★★★★☆ · **Pattern** Offline BIT on last occurrence
> **LeetCode cousin** Subarrays with K Different Integers (LC 992) —
> distant cousin; the shared idea is "charge each value to one index"
> **Harness** FastIO required

---

## 1. The problem

You have a fixed array of `n` integers and `q` queries. Each query
gives `a` and `b` and asks: **how many distinct values appear in
`x[a..b]`?** Nothing is ever updated.

**Input.** Line 1: `n` and `q`. Line 2: the `n` values. Then `q` lines
of `a b`.

**Output.** One line per query: the number of distinct values.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n` |

Time limit 1.00 s, memory limit 512 MB.

**Example.**

```
Input
5 3
3 2 3 1 2
1 3
2 4
1 5

Output
2
3
3
```

`x[1..3] = 3 2 3` holds `{3, 2}` → `2`. `x[2..4] = 2 3 1` holds three
different values → `3`. `x[1..5]` holds `{3, 2, 1}` → `3`, because the
repeats of `3` and `2` add nothing.

---

## 2. What is really being asked

**Counting distinct things is not decomposable, and that is the whole
difficulty.** Sum, min, max and gcd all merge: knowing the answer for
`[a,m]` and `[m+1,b]` gives the answer for `[a,b]`. Distinct-count does
not — two halves each holding `{1,2}` merge to `2`, or to `4`, and the
node summaries cannot tell you which. So no plain segment tree over the
values works, and there is nothing to be clever about in a merge.

**The fix is to make each value countable exactly once.** For a fixed
right end `b`, mark for every value its **last occurrence at or before
`b`** and mark nothing else. Then the distinct count of `[a,b]` is just
"how many marks lie in `[a,b]`" — an ordinary range-sum, which *is*
decomposable and which a Fenwick tree answers in `O(log n)`.

**The marks only depend on `b`, so sweep `b`.** Process queries
offline, sorted by their right endpoint. As `b` advances by one, at
most two marks move: the new element's old mark is cleared and a new
mark is set at `b`. Total mark movements over the whole sweep: `2n`.

**Structure verdict.** Fenwick tree over positions plus an offline
sweep. Not a segment tree (nothing to merge), not lazy propagation (no
range updates), not a sparse table (distinct-count is not idempotent
across overlaps), not Mo's algorithm (it works, but costs `O(n√q)`).

---

## 3. Brute force

**The honest first answer.** For each query, walk `a..b` inserting into
a `HashSet` and print its size.

**Cost.** Time `O(q·n)` set operations, space `O(n)`.

```
n = 2·10⁵ , q = 2·10⁵
q · n = 4·10¹⁰ HashSet insertions
Java  ≈ 10⁷ boxed ops/s  ⇒  ~4000 s
```

**Read it as:** four thousand seconds — and note the budget used is the
*boxed* one from the toolkit, `10⁷/s`, not `10⁸/s`, because a
`HashSet<Integer>` hashes and allocates on every insert.

- `q · n` — one full window walk per query
- boxing costs the extra order of magnitude on top of the algorithm

**The tempting half-fix that also dies.** Precompute a prefix count per
value: `cnt[v][i]`. Distinct-count is not a sum of per-value counts you
can subtract — you need "does this value appear at all in `[a,b]`",
which is a boolean per value, and there are up to `2·10⁵` distinct
values, giving a `2·10⁵ × 2·10⁵` table. Dead on memory.

---

## 4. Optimal approach

### The last-occurrence sweep, drawn

```
 array    3   2   3   1   2        values
 pos      1   2   3   4   5        1-indexed

 b = 1    [1] ·   ·   ·   ·        mark(1) for value 3
 b = 2    [1][1]  ·   ·   ·        mark(2) for value 2
 b = 3     0 [1][1]  ·   ·         3 reappears: clear 1, set 3
 b = 4     0 [1][1][1]  ·          new value 1
 b = 5     0  0 [1][1][1]          2 reappears: clear 2, set 5

 query [1,3] is answered at b = 3  ⇒  marks in [1,3] = 0+1+1 = 2  ✓
 query [2,4] is answered at b = 4  ⇒  marks in [2,4] = 1+1+1 = 3  ✓
 query [1,5] is answered at b = 5  ⇒  marks in [1,5] = 3          ✓
```

**Read it as:** exactly one position carries a mark for each value that
has appeared, and it is always that value's most recent position, so
counting marks inside `[a,b]` counts values whose latest appearance is
inside the window — which is exactly the distinct values of `[a,b]`.

- a value whose last occurrence is `< a` has no mark in the window,
  and indeed it does not occur in `[a,b]` at all
- a value occurring several times inside the window is counted once,
  at its rightmost position

### Why the mark must be the *last* occurrence

If you marked first occurrences instead, a value first seen before `a`
but reappearing inside `[a,b]` would be missed. Marking the last
occurrence as of `b` guarantees: value `v` is present in `[a,b]` **iff**
its mark is `≥ a`. That is the invariant.

**Invariant.** After processing position `i`, the BIT holds exactly one
`1` per distinct value in `x[1..i]`, placed at that value's last
occurrence index; every other position holds `0`.

### Steps

1. Compress the values (`xᵢ ≤ 10⁹`, but at most `n` of them are
   distinct) so `last[]` can be a plain `int[]`.
2. Pack each query as `(b, queryIndex)` into a `long` and sort — that
   orders queries by right endpoint with no boxing.
3. Sweep `i = 1 … n`. If this value was seen at `last[v]`, do
   `add(last[v], −1)`. Then `add(i, +1)` and `last[v] = i`.
4. Every query whose `b` equals `i` is answered now, as
   `sum(b) − sum(a − 1)`.

**Indexing convention.** The array, the BIT and the sweep are all
**1-indexed**; `last[v] = 0` is the sentinel for "never seen", which is
safe precisely because position `0` does not exist. The compressed
value ids and the query arrays are **0-indexed** Java arrays.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int n;
    static int[] bit;                 // 1-indexed, bit[0] unused

    static void add(int i, int v) {
        for (; i <= n; i += i & -i) bit[i] += v;
    }

    static int sum(int i) {           // marks in [1, i]
        int s = 0;
        for (; i > 0; i -= i & -i) s += bit[i];
        return s;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int q = io.nextInt();

        int[] a = new int[n + 1];
        for (int i = 1; i <= n; i++) a[i] = io.nextInt();

        // coordinate compression: values reach 10^9, count <= n
        int[] srt = Arrays.copyOfRange(a, 1, n + 1);
        Arrays.sort(srt);
        int u = 0;
        for (int i = 0; i < n; i++)
            if (i == 0 || srt[i] != srt[i - 1]) srt[u++] = srt[i];

        long[] qk = new long[q];      // b<<32 | query index
        int[] qa = new int[q];
        for (int t = 0; t < q; t++) {
            qa[t] = io.nextInt();
            qk[t] = ((long) io.nextInt() << 32) | t;
        }
        Arrays.sort(qk);              // orders queries by right end

        bit = new int[n + 1];
        int[] last = new int[u];      // 0 = value never seen yet
        int[] ans = new int[q];
        int p = 0;
        for (int i = 1; i <= n; i++) {
            int v = Arrays.binarySearch(srt, 0, u, a[i]);
            if (last[v] != 0) add(last[v], -1);   // move the mark
            add(i, 1);
            last[v] = i;
            while (p < q && (qk[p] >>> 32) == i) {
                int t = (int) qk[p];
                ans[t] = sum(i) - sum(qa[t] - 1);
                p++;
            }
        }
        for (int t = 0; t < q; t++) io.println(ans[t]);
        io.flush();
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
| HashSet per query | `O(q·n)` boxed | `O(n)` | ~4000 s — TLE |
| Per-value prefix table | `O(1)` query | `O(n²)` | 4·10¹⁰ cells — dead |
| Mo's algorithm | `O(n√q)` | `O(n)` | ~9·10⁷ — passes, tight |
| Offline BIT sweep | `O((n+q) log n)` | `O(n+q)` | ~7·10⁶ — comfortable |

Mo's algorithm is the answer people reach for first. It does work here
and it is `O((n + q)√n)` with a tiny constant, but in Java the block
reordering plus `2·10⁵ × 450` pointer moves sits uncomfortably close to
the limit. The BIT sweep is a clean order of magnitude faster.

---

## 7. Gotchas

- **Mark the last occurrence, not the first.** Marking first
  occurrences undercounts any value that starts before `a` and repeats
  inside the window. The sample does not catch this — `x[2..4]` has no
  such value — so the bug ships.
- **Sort queries by `b`, and answer them during the sweep.** If you
  sort by `a` instead, the mark layout is wrong for every query; if you
  answer queries after the sweep ends, every answer is the one for
  `b = n`.
- **`last[v] = 0` means "unseen", which works only because positions
  start at `1`.** With a 0-indexed array you need `−1` as the sentinel,
  and `add(-1, ...)` is an infinite loop in a BIT.
- **Compress the values.** `xᵢ ≤ 10⁹` so `int[] last = new int[10⁹]`
  is four gigabytes. Sort-and-dedupe plus `binarySearch` keeps
  everything primitive; a `HashMap<Integer,Integer>` also works here
  (`n` lookups, not `n²`) but is a habit worth not building — toolkit
  trap 6.
- **`sum(qa[t] - 1)` can be `sum(0)`.** That is fine: the loop
  condition `i > 0` returns `0` immediately. But never call
  `add(0, …)` — `0 + (0 & -0) = 0` loops forever.
- **Pack the query key, do not sort an `Integer[]` of pairs.** `b` in
  the high 32 bits and the query index in the low 32 keeps the sort
  primitive and stable in the way you need.

---

## 8. Interview angle

- **The probe is "which operations are decomposable?"** Naming
  distinct-count as non-decomposable, and then converting it into a
  decomposable one by fixing the right endpoint, is the entire
  interview. Say it before you draw anything.
- **The expected follow-up is "now allow updates."** Offline sorting by
  `b` dies instantly. The real answers are a BIT with a `TreeSet` of
  positions per value (see CSES 3356, the next file) or an offline
  3D-style CDQ divide and conquer. Saying "offline breaks, so I need
  per-value position sets" is the answer they want.
- **They may push on Mo's algorithm.** Know when it wins: no updates,
  `q` comparable to `n`, and an `add`/`remove` that is `O(1)`. Know
  when it loses: a `√` factor that Java cannot always afford, and no
  support for updates without the heavier `O(n^{5/3})` variant.
- **Transfers to LC 992 and LC 2261.** Any problem where you charge a
  repeated element to exactly one canonical index — last occurrence,
  previous-greater, next-smaller — is this same trick.
