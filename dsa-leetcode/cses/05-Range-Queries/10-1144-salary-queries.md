# 10. Salary Queries

> **CSES 1144** · [Task page](https://cses.fi/problemset/task/1144)
> **Difficulty** ★★★☆☆ · **Pattern** Fenwick over compressed values
> **LeetCode cousin** Count of Smaller Numbers After Self (LC 315) —
> same "BIT indexed by value, not by position" move
> **Harness** FastIO required

---

## 1. The problem

A company has `n` employees with salaries `p₁ … pₙ`. Process `q`
operations of two kinds: change one employee's salary, or count how
many employees currently earn a salary inside a given range.

**Input.** Line 1: `n` and `q`. Line 2: `n` integers `p₁ … pₙ`. Then
`q` lines, each either `! k x` (employee `k`'s salary becomes `x`) or
`? a b` (how many salaries lie in `[a, b]`).

**Output.** One line per `?` query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n, q` | `1 ≤ n, q ≤ 2·10⁵` |
| `pᵢ`, `x` | `1 ≤ pᵢ, x ≤ 10⁹` |
| `k` | `1 ≤ k ≤ n` |
| `a, b` | `1 ≤ a ≤ b ≤ 10⁹` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
5 3
3 7 2 2 5
? 2 3
! 3 6
? 2 3

Output
3
2
```

Salaries start as `3 7 2 2 5`; three of them (`3, 2, 2`) lie in
`[2,3]`. Employee 3's salary then jumps from `2` to `6`, leaving only
`3` and one `2` in range.

---

## 2. What is really being asked

**Flip the axis.** Every range-query instinct you have is indexed by
*position* — prefix sums over `p[1..n]`. That is useless here: the
query never mentions positions at all. It asks about the **value**
axis. So build the structure over salaries, not over employees.

**Concretely, keep a histogram.** `cnt[v]` = how many employees
currently earn exactly `v`. Then the query is a prefix-sum question
again, just on a different array:

```
answer(a, b) = cnt[a] + cnt[a+1] + … + cnt[b]
             = cntLE(b) − cntLE(a−1)
```

**Read it as:** the number of salaries in a range is the number at most
`b` minus the number strictly below `a`.

- `cntLE(v)` — how many employees earn `v` or less
- an update `! k x` is two histogram edits: `cnt[old]--`, `cnt[x]++`

**The obstacle is that `v` ranges to `10⁹`.** A literal `cnt` array is
4 GB. But at most `n + q ≤ 4·10⁵` distinct values ever exist — the
initial salaries plus every update value. Read all queries first,
collect those values, sort and dedupe, and the axis collapses to
`4·10⁵` slots. That is **coordinate compression**.

**Which structure over those slots?** The histogram needs point updates
and prefix sums, nothing else — the exact contract of a Fenwick tree,
smaller and shorter than a segment tree. Prefix sums are static and die
on the first `!`; a sparse table only does idempotent queries, so no
sums; Mo's algorithm is offline-only and does not want point updates.

---

## 3. Brute force

**The honest first idea.** Keep `p[1..n]` and answer each `?` by
scanning all employees; apply each `!` in `O(1)`.

```java
int c = 0;
for (int i = 1; i <= n; i++) if (p[i] >= a && p[i] <= b) c++;
```

**Cost.** Time `O(n·q)`, space `O(n)`.

```
n = q = 2·10⁵  ⇒  n·q = 4·10¹⁰ comparisons
Java ≈ 10⁸ simple ops/s  ⇒  ≈ 400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** with every operation a `?` query, the scan runs
`2·10⁵` times over `2·10⁵` salaries and there is no early exit.

- `n·q` — no structure at all, one pass per query

**The tempting wrong fix.** Sort the salaries and binary search both
ends: queries drop to `O(log n)`, but each update re-inserts into
sorted order — an `O(n)` `arraycopy`. The `O(n)` moved from the query
to the update; the worst case is unchanged. `TreeMap` is no better: it
orders keys but cannot count how many precede one.

---

## 4. Optimal approach

**Step one: compress.** Collect the `n` starting salaries and the `x`
of every `!` operation into one array, sort it, dedupe it. Call the
result `vals[1..M]`, `M ≤ n + q`.

```
employees  e1  e2  e3  e4  e5
salaries    3   7   2   2   5        update value: 6

flip the axis -> a histogram over distinct VALUES

rank        1   2   3   4   5
value       2   3   5   6   7
count       2   1   1   0   1
            └───┴───┘
            ? 2 3   =  count[1] + count[2]  =  3
```

**Read it as:** ranks `1..M` replace the `10⁹`-wide salary axis, and a
value range `[a,b]` becomes a contiguous rank range.

- `rank` — the position of a value in the sorted distinct list
- value `6` gets a rank even though nobody earns it yet, because a
  later `!` will need somewhere to put it

**Step two: a Fenwick tree over ranks.** `bit[i]` holds the sum of the
`i & -i` counts ending at rank `i`. A prefix query peels off one set
bit at a time:

```
pref(13):  13 = 1101b
           bit[13] + bit[12] + bit[8]
           13 ──▶ 12 ──▶ 8 ──▶ 0      (i -= i & -i)

add(5, +1): 5 = 0101b
           bit[5], bit[6], bit[8], …
           5 ──▶ 6 ──▶ 8 ──▶ 16       (i += i & -i)
```

**Read it as:** queries walk *down* by clearing the lowest set bit,
updates walk *up* by adding it — each path is at most `log₂M ≈ 19`
steps.

- `i & -i` — the lowest set bit of `i`, the length of `bit[i]`'s block

**Step three: one binary search is enough.** Define `ub(v)` as the
first rank whose value is strictly greater than `v`. Then
`cntLE(v) = pref(ub(v) − 1)`, and because values are distinct, the rank
of a value `v` that is definitely present is also `ub(v) − 1`. One
helper serves both jobs.

**The steps.**

1. Read everything, including all `q` operations, before answering —
   you need the future update values to build the axis.
2. Sort + dedupe into `vals[1..M]`. Shuffle before sorting (Trap 4).
3. Seed the BIT with the starting histogram in `O(M)`.
4. `! k x`: `add(rank(cur[k]), -1)`, `cur[k] = x`, `add(rank(x), +1)`.
5. `? a b`: print `cntLE(b) - cntLE(a-1)`.

**Invariant.** `pref(i)` always equals the number of employees whose
current salary has rank `≤ i`, so the BIT is a live histogram of the
salary multiset.

---

## 5. Java solution

**Index convention.** Ranks are **1-indexed** (`vals[1..M]`), employees
are **1-indexed** (`cur[1..n]`), the Fenwick array is **1-indexed**
with slot `0` unused — a BIT must be, since `0 & -0 = 0` makes the
update loop spin forever. The only 0-indexed arrays are the raw query
buffers `type/qa/qb`, and they never touch the tree.

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static int M;
    static int[] vals;   // 1-indexed sorted distinct salaries
    static int[] bit;    // 1-indexed Fenwick over ranks

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        int[] cur = new int[n + 1];
        int[] all = new int[n + q];
        int c = 0;
        for (int i = 1; i <= n; i++) {
            cur[i] = io.nextInt();
            all[c++] = cur[i];
        }
        byte[] type = new byte[q];
        int[] qa = new int[q], qb = new int[q];
        for (int i = 0; i < q; i++) {
            char op = io.nextChar();       // '!' or '?'
            qa[i] = io.nextInt();
            qb[i] = io.nextInt();
            if (op == '!') { type[i] = 0; all[c++] = qb[i]; }
            else type[i] = 1;
        }

        int[] tmp = Arrays.copyOf(all, c);
        shuffle(tmp);                      // Trap 4: anti-quicksort
        Arrays.sort(tmp);
        vals = new int[c + 1];
        M = 0;
        for (int i = 0; i < c; i++)
            if (i == 0 || tmp[i] != tmp[i - 1]) vals[++M] = tmp[i];

        bit = new int[M + 1];
        for (int i = 1; i <= n; i++) bit[ub(cur[i]) - 1]++;
        for (int i = 1; i <= M; i++) {     // O(M) Fenwick build
            int j = i + (i & -i);
            if (j <= M) bit[j] += bit[i];
        }

        for (int i = 0; i < q; i++) {
            if (type[i] == 0) {
                add(ub(cur[qa[i]]) - 1, -1);
                cur[qa[i]] = qb[i];
                add(ub(qb[i]) - 1, 1);
            } else {
                io.println(cntLE(qb[i]) - cntLE(qa[i] - 1));
            }
        }
        io.flush();
    }

    // first rank whose value is > key; M+1 when none is
    static int ub(int key) {
        int lo = 1, hi = M + 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (vals[mid] > key) hi = mid; else lo = mid + 1;
        }
        return lo;
    }

    static int cntLE(int key) { return pref(ub(key) - 1); }

    static void add(int i, int d) {
        for (; i <= M; i += i & -i) bit[i] += d;
    }

    static int pref(int i) {
        int s = 0;
        for (; i > 0; i -= i & -i) s += bit[i];
        return s;
    }

    static void shuffle(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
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
            int ch = read();
            while (ch <= ' ') ch = read();
            boolean neg = ch == '-';
            if (neg) ch = read();
            int x = 0;
            while (ch >= '0') { x = x * 10 + ch - '0'; ch = read(); }
            return neg ? -x : x;
        }

        char nextChar() throws IOException {
            int ch = read();
            while (ch <= ' ') ch = read();
            return (char) ch;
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Scan per query | `O(n·q)` | `O(n)` | 400 s — TLE |
| Sorted array + binary search | `O(q·n)` on updates | `O(n)` | TLE |
| **BIT over compressed values** | `O((n+q) log M)` | `O(n+q)` | ~0.15 s |

`M ≤ 4·10⁵`, so `log₂M ≈ 19` and the whole run is about `1.5·10⁷`
array touches. The dominant cost is the `O(M log M)` sort in the
compression step, which is a one-off.

---

## 7. Gotchas

- **Read every query before building the axis.** Compress only the
  initial salaries and the first `! k x` with a brand-new `x` has no
  rank — you crash or silently place it wrong. This offline first pass
  is the step people forget. The sample's `6` is exactly that case.
- **`? a b` uses `a-1`, and `a` can be `1`.** Then `ub(0) = 1` and
  `pref(0) = 0`, correct only because `pref` guards `i > 0`. An
  unguarded loop spins forever at `i = 0`.
- **Shuffle before `Arrays.sort(int[])`.** `4·10⁵` values straight from
  input are the shape an anti-quicksort test targets (Trap 4). Sorting
  boxed `Integer[]` is the alternative — do not do both.
- **Nothing here overflows `int`:** counts are bounded by `n`. One of
  the few files in this section where `long` is unnecessary — verify
  that claim rather than assuming it.
- **One `StringBuilder`, one flush.** Up to `2·10⁵` answer lines is
  Trap 2 territory.

---

## 8. Interview angle

- **The probe is "which axis do you index?"** Candidates who say
  "segment tree over the array" have not read the query. "The query is
  over the value axis, so the structure goes there" turns the
  interview.
- **Expect "values reach `10⁹`, now what?"** Two right answers: offline
  compression (this file) or a **dynamic segment tree** allocating
  nodes over `[1, 10⁹]` lazily. The dynamic tree is the one you need
  when queries must be answered online — when you cannot read them all
  up front. Naming that trade-off is the point.
- **Expect "now report the k-th smallest salary".** Same BIT, different
  traversal: the binary-lifting descent from problem 09. Reusing the
  structure instead of rebuilding is the senior signal.
- **Transfers to LC 315 / LC 327 (Count of Range Sum)** — the same
  BIT-over-values with the loop order changed.
