# 20. Subsets with Fixed Average

> **CSES 3302** · [Task page](https://cses.fi/problemset/task/3302)
> **Difficulty** ★★★★☆ · **Pattern** Shift-to-zero subset-sum counting
> **LeetCode cousin** Target Sum (494)
> **Harness** BufferedReader is fine

---

## 1. The problem

You are given `n` integers and a target `a`. Count the **non-empty
subsets** whose average is exactly `a`. Subsets are identified by
position, so two equal values at different indices are different
elements. Print the count modulo `10⁹ + 7`.

**Input** — line 1: `n` and `a`. Line 2: `n` integers `x₁ … xₙ`.

**Output** — one integer, the count mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 500` |
| `a` | `1 ≤ a ≤ 500` |
| `xᵢ` | `1 ≤ xᵢ ≤ 500` |
| Time limit | 1.00 s |

**Example**

```
Input                 Output
5 2                   7
1 1 2 3 4
```

The seven subsets, by index: `{2}`; `{1,3}` and `{1',3}` using either
copy of `1`; `{1,2,3}` and `{1',2,3}`; `{1,1',4}`; `{1,1',2,4}`. Check
the last one: `1+1+2+4 = 8`, length `4`, average `2`.

---

## 2. What is really being asked

**Classification first.** This is a **counting knapsack** wearing an
average costume. It belongs next to *Money Sums* and *Coin
Combinations* in
[03 — Dynamic Programming](../03-Dynamic-Programming/), and its
answer-mod-`10⁹+7` shape puts it with
[16 — Counting Problems](../16-Counting-Problems/). There is no
greedy, no sorting, no clever formula — the whole problem is one
change of variable followed by a standard 0/1 subset-sum count.

**The change of variable.** "Average equals `a`" drags an unwanted
variable into the problem: the subset's size `k`. Push it through:

```
  (sum of chosen) / k = a
     ⇔  sum of chosen = a · k
     ⇔  (sum of chosen) − a · k = 0
     ⇔  Σ over chosen of (xᵢ − a) = 0
```

**Read it as:** subtract `a` from every element once, up front, and the
size `k` vanishes — because each chosen element contributes exactly one
`−a` of its own.

**Watch it happen on two elements.** With `a = 2`, the subset `{1, 3}`
has average `2`. Shift: `1 − 2 = −1` and `3 − 2 = +1`, and `−1 + 1 = 0`
with no mention of the size. The same shift turns `{1, 1, 2, 4}` into
`−1, −1, 0, +2`, which also sums to `0`. Every average constraint in
this problem is a **balance** constraint after the shift.

**So the real task is:** count subsets of `y₁ … yₙ` (where `yᵢ = xᵢ−a`)
that sum to `0`, then subtract `1` for the empty subset, which trivially
sums to `0` and is not allowed.

---

## 3. Brute force

**The honest first idea.** Enumerate all `2ⁿ` subsets, sum each, test
`sum == a · size`.

**Cost.** Time `O(2ⁿ · n)`, space `O(1)`.

```
n = 500  ⇒  2⁵⁰⁰ ≈ 3 × 10¹⁵⁰ subsets
the universe has ~10⁸⁰ atoms  ⇒  not a plan
```

**The natural DP, and why it still fails.** Before the shift, the
obvious state is `dp[k][s]` = number of subsets of size `k` with sum
`s`, answered at `dp[k][a·k]` summed over `k`. Sums reach
`500 × 500 = 250 000`, so:

```
 states      = 500 sizes × 250 001 sums ≈ 1.25 × 10⁸
 transitions = 500 items × that         ≈ 6.25 × 10¹⁰
Java does ~10⁸ simple ops/s  ⇒  ~600 s  ⇒  TLE, and the
table alone is 500 MB as ints  ⇒  MLE (limit 512 MB)
```

**Read it as:** the size dimension is what kills it — both the memory
and the transition count are multiplied by `500` purely to remember
`k`. The shift deletes that dimension for free.

**The shifted DP, naively.** After shifting, one array indexed by the
running sum, which now ranges over `[−249 500, +250 000]`. That is
`500 × 500 000 = 2.5 × 10⁸` transitions: roughly `2.5 s`. Correct,
elegant, and still too slow. One more observation is needed.

---

## 4. Optimal approach

Split the shifted values by sign. Zeros are free passengers — a zero
can be in or out of any balanced subset without disturbing it.

```
  x :   1     1     2     3     4         a = 2
  y :  -1    -1     0    +1    +2         y = x - a
        └──┬──┘     │     └──┬──┘
         NEG(2)   zero     POS(2)
        sum N = 2          sum P = 3
```

Any subset summing to `0` is exactly: *some* negatives with total
magnitude `t`, *some* positives with total `t`, and *any* choice of
zeros. So:

```
 answer = ( Σ over t of dpN[t] · dpP[t] ) · 2^z  −  1
```

**Read it as:** for each balance point `t`, multiply the ways to reach
`−t` from below by the ways to reach `+t` from above; the zeros double
independently; the `−1` removes the empty subset.

- `dpN[t]` — subsets of the negative magnitudes summing to `t`
- `dpP[t]` — subsets of the positive values summing to `t`
- `z` — how many shifted values are exactly `0`
- both DPs include `dp[0] = 1`, the empty side

On the sample, with `t` capped at `min(N, P) = 2`:

| `t` | `dpN[t]` | `dpP[t]` | product |
|---|---|---|---|
| 0 | 1 | 1 | 1 |
| 1 | 2 (either `−1`) | 1 (the `+1`) | 2 |
| 2 | 1 (both `−1`) | 1 (the `+2`) | 1 |

Sum `= 4`, times `2¹ = 8`, minus `1` = **7**. Matches.

**Why this is now fast — the bound that makes the problem.** Cap both
tables at `T = min(N, P)`; beyond that one side cannot reach. A shifted
positive is at most `500 − a`, a shifted negative magnitude at most
`a − 1`, and the two groups share `500` slots. Worst case is the
balance point:

```
 a = 250 : positives ≤ 250 each, negatives ≤ 249 each
 250 of each ⇒ P = 62 500, N = 62 250, T = 62 250
 work = 500 items × 62 251 ≈ 3.1 × 10⁷   ⇒ ~100 ms
```

**Read it as:** one side can only be large when its values are large,
which forces the other side's values to be small — so `min(N, P)` can
never approach `250 000`. It tops out near `62 500`, a `4×` cut in the
sum range and a `500×` cut versus the size-indexed DP.

**The DP itself** is the textbook 0/1 count, iterated downward so each
item is used at most once:

```
 for each value w:
     for s from T down to w:
         d[s] = d[s] + d[s − w]     (mod 10⁹+7)
```

**Invariant.** After processing the first `i` values, `d[s]` is the
number of subsets of those `i` values whose sum is exactly `s`, for
every `s ≤ T`.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StreamTokenizer;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        StreamTokenizer in = new StreamTokenizer(
            new BufferedReader(new InputStreamReader(System.in)));
        in.nextToken(); int n = (int) in.nval;
        in.nextToken(); int a = (int) in.nval;

        int[] pos = new int[n], neg = new int[n];
        int np = 0, nn = 0, zeros = 0;
        long sumP = 0, sumN = 0;
        for (int i = 0; i < n; i++) {
            in.nextToken();
            int y = (int) in.nval - a;      // shift by the target
            if (y > 0) { pos[np++] = y; sumP += y; }
            else if (y < 0) { neg[nn++] = -y; sumN += -y; }
            else zeros++;
        }

        int t = (int) Math.min(sumP, sumN);   // <= ~62 500
        int[] dp = knap(pos, np, t);
        int[] dn = knap(neg, nn, t);

        long s = 0;
        for (int k = 0; k <= t; k++)
            s += (long) dp[k] * dn[k] % MOD;
        s %= MOD;

        long ans = s * power(2, zeros) % MOD;
        ans = (ans - 1 + MOD) % MOD;          // drop the empty set
        System.out.println(ans);
    }

    // counts subsets of v[0..m) by sum, capped at cap
    static int[] knap(int[] v, int m, int cap) {
        int[] d = new int[cap + 1];
        d[0] = 1;
        for (int i = 0; i < m; i++) {
            int w = v[i];
            for (int s = cap; s >= w; s--) {
                int x = d[s] + d[s - w];
                if (x >= MOD) x -= MOD;       // cheaper than %
                d[s] = x;
            }
        }
        return d;
    }

    // 00-Java-Toolkit.md §6
    static long power(long b, long e) {
        long r = 1; b %= MOD;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % MOD;
            b = b * b % MOD;
            e >>= 1;
        }
        return r;
    }
}
```

Only `501` numbers are read, so the cheap harness from
00-Java-Toolkit.md §3.1 is correct here; `StreamTokenizer` also
survives the input being split across lines however CSES likes.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All subsets | `O(2ⁿ·n)` | `O(1)` | `2⁵⁰⁰`, hopeless |
| `dp[k][sum]` | `O(n²·V)` | `O(n·V)` | ~600 s + 500 MB |
| Shift, one array | `O(n·V)` | `O(V)` | ~2.5 s, TLE |
| Shift + sign split | `O(n·T)` | `O(T)` | ~100 ms, AC |

with `V ≈ 250 000` the raw sum range and `T ≤ 62 500` the capped one.

---

## 7. Gotchas

- **Subtract the empty subset, exactly once.** It sums to `0` and the
  DP counts it (as `dp[0]·dn[0]·2⁰`). The statement says *non-empty*.
  Forget the `−1` and the sample prints `8`.
- **Subtract under the modulus.** `(ans - 1 + MOD) % MOD` — `ans` can
  legitimately be `0` after the reduction, and Java's `%` keeps the
  sign of the dividend, so a bare `ans - 1` can print `-1`.
- **The zero group is a power of two, not a knapsack.** Shifted zeros
  are individually free, so they contribute `2ᶻ`. Folding them into
  either knapsack instead makes `d[0]` grow and double-counts.
- **Cap the tables at `min(N, P)`, not at `max`.** Capping at the
  larger one is still correct but costs `4×` the time; capping at the
  *sum* range costs `20×` and TLEs.
- **`dp[k] * dn[k]` needs a `long` cast.** Two values below `10⁹`
  multiply to `10¹⁸`; in `int` this silently wraps. Trap 3 in
  00-Java-Toolkit.md.
- **Iterate the knapsack downward.** Upward turns 0/1 into unbounded
  and counts subsets that reuse an element. On the sample that prints
  a larger number, not an error.

---

## 8. Interview angle

- The whole interview is the first 30 seconds: can you say "average
  equals `a` is the same as the shifted values summing to zero"? Say
  it, write `yᵢ = xᵢ − a`, and the problem collapses to a knapsack the
  interviewer already believes you can write.
- **Expected follow-up:** "your sums go negative — how do you index the
  array?" Two valid answers: an offset (`d[s + OFFSET]`), or the sign
  split used here. Say the split also buys the `4×` speedup and you
  are done.
- **Second follow-up:** "count subsets of size exactly `k` with average
  `a`." Now the size dimension really is needed and you are back to
  `dp[k][s]` — but only over the shifted values, where `s = 0` is the
  single target, so the table is `O(n · T)` and survives.
- **Transfers to:** LeetCode 494 (Target Sum — literally a shift then
  subset-sum count), 416 (Partition Equal Subset Sum), 698. Every one
  of them is "make a constraint into a sum, then knapsack it."
