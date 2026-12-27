# 10. Missing Coin Sum

> **CSES 2183** · [Task page](https://cses.fi/problemset/task/2183)
> **Difficulty** ★★★☆☆ · **Pattern** Sort + greedy reachability
> **LeetCode cousin** Patching Array — LC 330
> **Harness** FastIO required

## 1. The problem

You hold `n` coins with positive integer values. Using any subset of
them (each coin at most once), you can form various sums. Find the
**smallest positive integer sum you cannot form**.

**Input.** Line 1: the integer `n`. Line 2: `n` integers
`x₁ x₂ … xₙ`, the coin values.

**Output.** One integer: the smallest sum that is not creatable.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2 · 10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
5
2 9 1 2 7

Output:
6
```

With `1, 2, 2` you can build `1, 2, 3, 4, 5`. You cannot build `6`:
the only coins left are `7` and `9`, both already too big, and
`1 + 2 + 2 = 5` is everything the small coins can do.

## 2. What is really being asked

**This is not a subset-sum problem, even though it smells like one.**
Subset-sum over `2·10⁵` coins with values to `10⁹` is hopeless by
enumeration or by DP — the sum axis alone is `2·10¹⁴` wide. The moment
you notice the search space cannot be touched, you know the answer has
structure you are supposed to exploit.

**The structure: coverage is an interval, not a scattered set.** The
right question is not "which sums can I make" but "what is the largest
`r` such that I can make *every* value in `1 … r`". That single number
is the whole state. It is a prefix-reachability argument, the same
shape as the classic Jump Game reasoning.

**Then sorting makes the interval grow greedily.** Process coins from
smallest up. A coin either lands inside or just past the covered
interval — in which case it extends it — or it leaves a hole, and that
hole is the answer. The transferable pattern is **sort ascending, keep
one "reach" scalar, stop at the first gap**.

## 3. Brute force

**The honest first idea.** Generate every subset sum, drop them in a
hash set, then scan upward from `1` for the first missing value.

**Cost.** Time `O(2ⁿ)`, space `O(2ⁿ)`.

```
n = 2·10⁵  ⇒  2²⁰⁰⁰⁰⁰ subsets
n = 30     ⇒  2³⁰ ≈ 10⁹ subsets already ≈ 10 s
```

**The slightly-less-naive DP is also dead.** A boolean
`reachable[sum]` table is `O(n · Σx)` time and `O(Σx)` memory:
`2·10⁵ × 2·10¹⁴` operations and `2·10¹⁴` booleans. Memory alone is
`200 TB` against a `512 MB` limit. Both approaches fail for the same
reason — they treat the reachable sums as an arbitrary set when it is
really a contiguous block.

## 4. Optimal approach

**The invariant, stated once.** Sort ascending. After processing some
prefix of the coins, let `reach` be the sum of that prefix. The claim
is that **every** integer in `[0, reach]` is formable from that prefix
and nothing outside it is.

**Why the invariant survives one more coin.** Suppose `[0, r]` is
covered and the next coin has value `c`. Not using `c` keeps `[0, r]`;
using `c` shifts that whole block up to `[c, c + r]`. The union is
contiguous exactly when the two blocks touch:

```
   old block        shifted-by-c block
   [0 .......... r]      [c .......... c+r]
                  └───┬───┘
        no hole  ⇔  c ≤ r + 1

   c ≤ r+1  ⇒  union = [0, r + c]   (invariant restored)
   c > r+1  ⇒  r+1 is a hole
```

**Read it as:** adding a coin of value `c` to a covered range `[0, r]`
keeps the range unbroken if and only if `c` is no larger than `r + 1`.

- `r` — the current reach, the largest fully covered sum
- `c` — the value of the coin being considered

**Why the first gap is final.** The coins are sorted, so every coin
after `c` is `≥ c > r + 1`. Any subset using one of them already sums
to more than `r + 1`, and any subset avoiding them maxes out at `r`.
So `r + 1` is unformable by *any* subset — you can stop immediately.

**Trace the sample,** sorted `1 2 2 7 9`:

```
┌──────┬──────────┬───────────────────┬──────────────┐
│ coin │ reach r  │ test c ≤ r + 1 ?  │ new reach    │
├──────┼──────────┼───────────────────┼──────────────┤
│  —   │    0     │        —          │      0       │
│  1   │    0     │  1 ≤ 1   ✓        │      1       │
│  2   │    1     │  2 ≤ 2   ✓        │      3       │
│  2   │    3     │  2 ≤ 4   ✓        │      5       │
│  7   │    5     │  7 ≤ 6   ✗        │  stop → 6    │
└──────┴──────────┴───────────────────┴──────────────┘
```

**The steps.**

1. Sort the coins ascending (shuffle first — toolkit trap 4).
2. Set `reach = 0`.
3. For each coin `c`: if `c > reach + 1`, break.
4. Otherwise `reach += c`.
5. Print `reach + 1`.

**Invariant.** At the top of every iteration, `reach` equals the sum of
all coins consumed so far, and every integer in `[0, reach]` is
formable from exactly those coins.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] x = new int[n];
        for (int i = 0; i < n; i++) x[i] = io.nextInt();
        sort(x);
        long reach = 0;             // all of [0, reach] is formable
        for (int i = 0; i < n; i++) {
            if (x[i] > reach + 1) break;   // hole found, done
            reach += x[i];
        }
        io.println(reach + 1);
        io.flush();
    }

    // shuffle first: kills dual-pivot quicksort's worst case
    static void sort(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
        Arrays.sort(a);
    }

    // ---------- reusable harness ----------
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

`reach` is `long`: all coins at `10⁹` sum to `2·10¹⁴`, and the printed
answer `reach + 1` can be `2·10¹⁴ + 1`.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Enumerate subsets | `O(2ⁿ)` | `O(2ⁿ)` | Dies past n ≈ 25 |
| Subset-sum DP | `O(n·Σx)` | `O(Σx)` | 200 TB — MLE |
| Sort + greedy reach | `O(n log n)` | `O(n)` | Accepted, ~3·10⁶ ops |

## 7. Gotchas

- **`int` overflow on `reach`.** `2·10⁵` coins of `10⁹` reach
  `2·10¹⁴`. With an `int` accumulator, `reach` wraps negative, the
  test `x[i] > reach + 1` fires early, and you print a small wrong
  answer that looks entirely believable.
- **The comparison is `> reach + 1`, not `> reach`.** A coin exactly
  equal to `reach + 1` is the most useful coin there is — it extends
  coverage seamlessly. Getting this off by one turns `1 1 1` into
  answer `2` instead of `4`.
- **Answer `1` is a real case.** If the smallest coin is `2` or more,
  the loop breaks immediately and prints `0 + 1 = 1`. No special case
  needed, but check it by hand before you trust the code.
- **All coins consumed is also a real case.** `1 2 4 8` covers
  `[0, 15]`, so the answer is `16` — printed by the same
  `reach + 1` line after the loop ends naturally.
- **Do not sort descending.** The greedy is only valid smallest-first;
  largest-first destroys the interval invariant on the very first coin.

## 8. Interview angle

- **What is probed:** whether you can spot that the reachable set is an
  interval. Candidates who miss it start designing a bitset DP and
  spend the round optimising something unsalvageable. Say "the set of
  formable sums is contiguous" out loud and you have passed.
- **The follow-up, guaranteed:** "prove the greedy." Give the
  two-interval argument: `[0, r]` and `[c, c+r]` merge without a hole
  iff `c ≤ r + 1`, and after the first failure every remaining coin is
  even bigger, so the hole is permanent. That is a full proof.
- **The second follow-up, LC 330 exactly:** "you may *add* new coins —
  what is the minimum number of coins to add so that every sum up to
  `N` is formable?" Same loop; when `c > reach + 1`, insert a coin of
  value `reach + 1` (the greediest possible patch), count it, and
  double the reach. Same invariant, one extra counter.
- **Transfers to:** LC 330, LC 1798 (Maximum Number of Consecutive
  Values You Can Make — literally this problem), and LC 55 / 45 (Jump
  Game), which run the same "largest prefix I can fully cover" scalar.
