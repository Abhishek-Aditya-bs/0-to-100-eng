# 03. Distinct Values Splits

> **CSES 3190** · [Task page](https://cses.fi/problemset/task/3190)
> **Difficulty** ★★★☆☆ · **Pattern** Prefix-sum DP over a sliding window
> **LeetCode cousin** Restore The Array (1416)
> **Harness** FastIO required

---

## 1. The problem

Cut the array into **consecutive segments** so that inside every
segment all values are distinct. Count how many different ways to cut,
modulo `10⁹ + 7`.

Segments cannot be empty and every element lands in exactly one, so a
"way to cut" is a choice of which of the `n-1` gaps to cut at.

**Input** — line 1: `n`. Line 2: `n` integers `x_1 … x_n`.

**Output** — one integer: the count mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `x_i` | `1 ≤ x_i ≤ 10⁹` |
| Modulus | `10⁹ + 7` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
4            6
1 2 1 3
```

The six splits are `1|2|1|3`, `1|2|13`, `1|21|3`, `1|213`, `12|1|3`,
`12|13`. The seventh candidate `121|3` is illegal because `1 2 1`
repeats a value, and so is anything containing it.

---

## 2. What is really being asked

**Classify it first: this is a dynamic-programming problem wearing a
sliding window.** "Count the ways to cut a sequence" is the signature
of prefix DP — it belongs with [03 — Dynamic Programming]. The
"distinct values" clause is not a new idea; it is the standard
two-pointer window from [11 — Sliding Window Problems], reused to say
*where the last segment is allowed to start*.

**The DP writes itself.** Let `dp[i]` be the number of legal splits of
the prefix `x_1 … x_i`, with `dp[0] = 1` (one way to split nothing).
The last segment ends at `i` and starts somewhere at `j + 1`, so

```
dp[i] = Σ dp[j]   over every j with x_{j+1} … x_i all distinct
```

**Read it as:** decide where the final segment begins, then recurse on
everything to its left.

- `dp[j]` — splits of the prefix of length `j`
- `Σ` — sum over the legal choices of `j`

**The two facts that turn this into `O(n)`.** The legal `j` form a
**contiguous range**, not a scattered set — if a window ending at `i`
is distinct, every shorter one ending at `i` is too. And the left edge
of that range only moves right as `i` grows. So the sum is a
prefix-sum difference and the edge is a two-pointer: window bounds the
transition, prefix sums evaluate it in `O(1)`.

---

## 3. Brute force

**The honest first idea.** There are `n - 1` gaps and each is cut or
not, so enumerate all `2^{n-1}` subsets of gaps and validate each with
a hash set.

**Cost.** Time `O(2ⁿ · n)`, space `O(n)`.

```
n = 2·10⁵  ⇒  2^(n-1) splits, a number with ~60 000 digits
even n = 40 gives 2³⁹ ≈ 5·10¹¹ subsets
Java does ~10⁸ simple ops/s  ⇒  ~90 min at n = 40  ⇒  TLE
```

**Read it as:** the answer itself is astronomically large — the tell
that you are meant to *count* it, never enumerate it. The modulus on
the output line says the same thing.

- `2^{n-1}` — the number of gap subsets

**The DP repair, still too slow.** Write §2's recurrence literally:
for each `i`, walk `j` downward from `i - 1`, extending a `seen` set
until a duplicate appears, adding `dp[j]` as you go.

```
window length can be Θ(n)  (e.g. x = 1 2 3 … n, all distinct)
⇒ n · n = 2·10⁵ · 2·10⁵ = 4 × 10¹⁰ additions
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the recurrence is right and the implementation is
quadratic. Both the window scan and the summation have to become
`O(1)` amortised, and §4 fixes them with the two standard devices.

---

## 4. Optimal approach

Define `lo(i)` = the smallest start index such that `x_{lo(i)} … x_i`
are all distinct.

```
x =  1   2   1   3        (1-indexed)
i =  1   2   3   4

 i=1    [1]                 lo = 1
 i=2    [1 2]               lo = 1
 i=3     1 [2 1]            lo = 2   ← the 1 at i=3 hits the 1 at i=1
 i=4     1 [2 1 3]          lo = 2

 legal last segments end at i and start in [lo(i), i]
 ⇒ legal cut points j = start - 1 form the range
       lo(i) - 1  …  i - 1
```

**Read it as:** the window `[lo(i), i]` is the longest duplicate-free
stretch finishing at `i`; every suffix of it is a legal last segment,
and nothing longer is.

- `lo(i)` — leftmost legal start of a segment ending at `i`
- `j` — the index just before the last segment

**Step 1 — the range is contiguous.** If `x_{j+1} … x_i` are distinct
then so are `x_{j'+1} … x_i` for any `j' > j` — a sub-window. So the
legal `j` are exactly `j ≥ lo(i) - 1`, an interval.

**Step 2 — `lo` never moves left.** A distinct window ending at `i`
stays distinct when you drop `x_i`, so any start legal for `i` is legal
for `i - 1`. Hence `lo(i) ≥ lo(i-1)`: one pointer, `O(n)` movement.

**Step 3 — advance `lo` with `prev`.** Let `prev[i]` be the index of
the previous occurrence of `x_i`, or `0`. A window ending at `i` is
distinct exactly when it starts after **every** `prev[j]`, `j ≤ i`:

```
lo(i) = max( lo(i-1),  prev[i] + 1 )
```

**Read it as:** the only new conflict introduced by `x_i` is with its
own previous copy; push the left edge just past it and leave it alone
otherwise.

**Step 4 — prefix sums kill the inner loop.** Let
`ps[k] = dp[0] + dp[1] + … + dp[k-1]` (so `ps[0] = 0`). Then

```
dp[i] = ps[i] − ps[ lo(i) − 1 ]        (mod 10⁹ + 7)
```

**Read it as:** add up every `dp[j]` in the legal range with one
subtraction, then extend `ps` by one entry for the next round.

**The full trace on `1 2 1 3`.**

| `i` | `prev[i]` | `lo(i)` | legal `j` | `dp[i]` |
|---|---|---|---|---|
| 0 | — | — | — | 1 |
| 1 | 0 | 1 | `0…0` | 1 |
| 2 | 0 | 1 | `0…1` | 2 |
| 3 | 1 | 2 | `1…2` | 3 |
| 4 | 0 | 2 | `1…3` | 6 |

`dp[4] = 6`, matching the sample.

**Invariant.** Entering iteration `i`, `lo` holds `lo(i-1)` and `ps[i]`
holds `dp[0] + … + dp[i-1]` reduced mod `10⁹ + 7`.

**Getting `prev` without a HashMap** uses the same device as
[02 — Distinct Values Sum]: pack `value << 18 | index`, sort once, read
each element's predecessor inside its value group.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long[] p = new long[n];             // value << 18 | index
        for (int i = 1; i <= n; i++) {
            p[i - 1] = ((long) io.nextInt() << 18) | i;
        }
        shuffle(p);                         // beat quicksort's worst
        Arrays.sort(p);

        int mask = (1 << 18) - 1;           // 2^18 > 2·10^5
        int[] prev = new int[n + 1];        // 0 = value is new
        for (int k = 0; k < n; k++) {
            int idx = (int) (p[k] & mask);
            long val = p[k] >>> 18;
            prev[idx] = (k > 0 && (p[k - 1] >>> 18) == val)
                    ? (int) (p[k - 1] & mask)
                    : 0;
        }

        long[] dp = new long[n + 1];
        long[] ps = new long[n + 2];        // ps[k] = dp[0..k-1] sum
        dp[0] = 1;
        ps[1] = 1;
        int lo = 1;
        for (int i = 1; i <= n; i++) {
            if (prev[i] + 1 > lo) lo = prev[i] + 1;
            dp[i] = (ps[i] - ps[lo - 1] + MOD) % MOD;
            ps[i + 1] = (ps[i] + dp[i]) % MOD;
        }
        io.println(dp[n]);
        io.flush();
    }

    static void shuffle(long[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            long t = a[i]; a[i] = a[j]; a[j] = t;
        }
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

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Enumerate gap subsets | `O(2ⁿ·n)` | `O(n)` | impossible |
| DP, inner window scan | `O(n²)` | `O(n)` | ~400 s, TLE |
| DP + window + prefix | `O(n log n)` | `O(n)` | ~0.1 s, AC |

The `log n` is only the sort that builds `prev`; with compressed values
the whole algorithm is a single `O(n)` left-to-right pass.

---

## 7. Gotchas

- **`ps[lo - 1]` with `lo = 1` must read `ps[0] = 0`.** Size `ps` to
  `n + 2` and keep it 1-shifted; an off-by-one here silently drops
  `dp[0]` and halves every answer.
- **Subtract, add `MOD`, then reduce.** `ps[i] - ps[lo-1]` can be
  negative after reduction and Java's `%` keeps the dividend's sign:
  `(-3) % 7` is `-3` (00-Java-Toolkit.md §6).
- **`lo` is monotone — never reset it inside the loop.** Recomputing
  it per `i` is the `O(n²)` version in disguise.
- **`prev[i] + 1 > lo`, not `prev[i] > lo`.** The window must start
  strictly after the previous copy.
- **`dp[0] = 1` is the empty split, not a hack.** Set it to `0` and
  every answer becomes `0`. And `n = 1` must print `1`.

---

## 8. Interview angle

- **The probe is recognising the contiguous transition range.** Most
  candidates reach `dp[i] = Σ dp[j]` fast and then stall on making the
  sum cheap. "The legal `j` are an interval whose left edge is
  monotone" is the whole solution; the code is fifteen lines.
- **The follow-up: segments with *at most* k distinct values.** Same
  shape — `lo(i)` is still monotone, so the two-pointer keeps a
  distinct-count instead of a duplicate flag. Nothing else changes.
- **The harder follow-up: minimise the number of segments.** The DP
  becomes a min, the prefix-sum trick dies, and you need a
  sliding-window minimum (monotonic deque) or a segment tree over `dp`.
- **Transfers to** LeetCode 1416 (Restore The Array — count splits
  where the range of legal starts moves monotonically), 2478 (Number of
  Beautiful Partitions), and 3 / 1695 for the window itself.
