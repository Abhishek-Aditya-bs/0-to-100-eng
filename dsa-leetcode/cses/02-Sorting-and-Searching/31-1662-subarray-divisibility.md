# 31. Subarray Divisibility

> **CSES 1662** · [Task page](https://cses.fi/problemset/task/1662)
> **Difficulty** ★★★☆☆ · **Pattern** Prefix sum modulo, bucket count
> **LeetCode cousin** Subarray Sums Divisible by K (LC 974) — same
> algorithm, same negative-modulo trap
> **Harness** FastIO required

---

## 1. The problem

You are given an array of `n` integers, possibly negative. Count the
contiguous subarrays whose sum is divisible by `n` — the divisor is
the array's own length.

**Input.** First line: `n`. Second line: `a₁ … aₙ`.

**Output.** One integer — the number of such subarrays.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `aᵢ` | `−10⁹ ≤ aᵢ ≤ 10⁹` — **negatives allowed** |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5
3 1 2 7 4

Output
1
```

Only `[1, 2, 7]` works: it sums to `10`, and `10` is divisible by
`5`. Every other window leaves a remainder.

---

## 2. What is really being asked

**This is problem 30 with one substitution.** There you counted pairs
of prefix sums with `Pⱼ − Pᵢ = x`. Here you count pairs with
`Pⱼ − Pᵢ ≡ 0 (mod n)`, and that congruence rearranges to something
much friendlier:

```
Pⱼ − Pᵢ ≡ 0 (mod n)   ⇔   Pⱼ ≡ Pᵢ (mod n)
```

**Read it as:** a window is divisible by `n` exactly when its two
endpoint prefix sums land in the same residue class.

- `≡ (mod n)` — "leaves the same remainder when divided by `n`"
- `Pⱼ` — the sum of the first `j` elements, with `P₀ = 0`

**So stop tracking sums and track remainders.** Bucket the `n + 1`
prefixes `P₀ … Pₙ` by residue. If a bucket ends up with `k` prefixes
in it, every one of the `k(k−1)/2` pairs inside that bucket is a valid
subarray, and pairs across buckets never are.

**And the divisor being `n` is a gift.** Residues live in `0 … n−1`,
a range you know before reading the data, so the "hash map" collapses
to a plain `int[n]`. That is toolkit trap 6 dodged outright: no
boxing, no hashing, no rehash — one array index per element.

**A free corollary worth knowing.** There are `n + 1` prefixes and
only `n` residues, so by pigeonhole two must collide: a non-empty
subarray with sum divisible by `n` **always exists**. The answer is
never zero.

---

## 3. Brute force

**Said out loud.** "Prefix sums, then test every pair `i < j` for
`(Pⱼ − Pᵢ) % n == 0`." Correct and one line of logic — but it is the
same quadratic pair scan as the last problem.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ pairs, each with a division
Java ≈ 10⁸ simple ops/s, and % is several ops
⇒  well over 200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** twenty billion pair tests, each carrying an integer
division, land two-plus orders of magnitude outside a one-second
budget.

- `%` — integer remainder, roughly `20–40` cycles on a `long`, so the
  real constant here is worse than the plain-comparison brute force

---

## 4. Optimal approach

One sweep. Reduce the running sum mod `n`, look up how many earlier
prefixes had that residue, add it, then record yourself.

```
 a        =      3    1    2    7    4        n = 5

 j        =  0   1    2    3    4    5
 P        =  0   3    4    6   13   17
 P mod 5  =  0   3    4    1    3    2
                 ▲              ▲
                 └───── same ───┘
                 residue 3 at j=1 and j=4
                 ⇒ window a[2..4] = 1+2+7 = 10  ✓

 bucket counts after the whole sweep, residue → k
   0:1   1:1   2:1   3:2   4:1
 pairs   = Σ k(k−1)/2 = 0+0+0+1+0 = 1   ← answer
```

**Read it as:** every bucket of size `k` contributes `k(k−1)/2`
subarrays, and summing that over the buckets is the answer.

- `k(k−1)/2` — the number of ways to pick two of the `k` prefixes in a
  bucket; the earlier one is `i`, the later one is `j`

**The steps.**

1. `cnt = new int[n]`, `cnt[0] = 1` — the empty prefix `P₀ = 0` is
   already in residue class `0`.
2. `sum = 0`, `ans = 0`.
3. For each `aᵢ`: `sum += aᵢ`; `r = ((sum % n) + n) % n`.
4. `ans += cnt[r]`, then `cnt[r]++`. **Query before increment.**
5. Print `ans`.

**Why the running total equals the `Σ k(k−1)/2` formula.** When the
`t`-th member of a bucket arrives, it pairs with the `t − 1` members
already there. Summing `0 + 1 + … + (k−1)` over the arrivals gives
exactly `k(k−1)/2`. Incremental counting and the closed form are the
same number; the sweep just never needs a second pass.

**Invariant.** At the moment of the lookup for index `j`, `cnt[r]`
holds the number of indices `i < j` with `Pᵢ ≡ r`. Never `i = j`,
never `i > j` — which is why no empty window is counted.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();

        // residues are 0..n-1, a known range: int[] beats HashMap
        int[] cnt = new int[n];
        cnt[0] = 1;              // the empty prefix P0 = 0

        long sum = 0;            // reaches 2e14, must be long
        long ans = 0;            // reaches 2e10, must be long
        for (int i = 0; i < n; i++) {
            sum += io.nextInt();
            // Java's % keeps the dividend's sign: -3 % 5 == -3
            int r = (int) (((sum % n) + n) % n);
            ans += cnt[r];       // count, THEN record
            cnt[r]++;
        }

        io.println(ans);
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
| All prefix pairs | `O(n²)` | `O(n)` | TLE (200 s+) |
| Prefix + `HashMap` | `O(n)` avg | `O(n)` boxed | Passes, wasteful |
| **Prefix + `int[n]`** | `O(n)` | `O(n)` ints | **Accepted**, best |

---

## 7. Gotchas

- **Java's `%` is a remainder, not a modulus.** `-3 % 5` is `-3`, not
  `2`, so a raw `sum % n` indexes the array with a negative number and
  throws `ArrayIndexOutOfBoundsException` — or, worse, quietly gives
  a wrong count if you clamp it. Always `((sum % n) + n) % n`.
  Toolkit §6 makes the same point about `sub`.
- **`ans` must be `long`.** An array of `n` zeros makes every one of
  the `n(n+1)/2 = 2·10¹⁰` subarrays divisible by `n`. That is ten
  times `Integer.MAX_VALUE`, and it is a real CSES test.
- **`sum` must be `long`.** `2·10⁵` values of `10⁹` reach `2·10¹⁴`.
  You could reduce mod `n` on every step and keep an `int`, but the
  `long` costs nothing and removes a whole class of mistakes.
- **Seed `cnt[0] = 1` before the loop.** Without it, every subarray
  that starts at index `1` is missed — including the whole array.
- **Count before you increment.** `ans += cnt[r]++` is correct;
  `cnt[r]++; ans += cnt[r];` counts each prefix against itself and
  inflates the answer by exactly `n`.
- **The divisor is `n`, not some given `k`.** Easy to misread. If it
  were an arbitrary `k` you would size the bucket array `k` instead —
  that is LC 974, the identical algorithm.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you turn "divisible by `k`"
  into "equal residues" without being nudged. That one rewrite is the
  whole problem; everything after it is bookkeeping you have already
  done in LC 560.
- **The follow-up they always ask.** "What if the numbers are
  negative?" — which is really a question about your language's `%`.
  Knowing that Java, C and C++ truncate toward zero while Python floors
  is a concrete, checkable piece of engineering knowledge, and they
  are checking it.
- **The elegant follow-up.** "Prove a valid subarray always exists."
  Pigeonhole on `n + 1` prefixes over `n` residues. It takes fifteen
  seconds to say and it signals comfort with counting arguments.
- **Where the pattern transfers.** LC 974 (divisible by `k`), LC 523
  (a subarray of length ≥ 2 divisible by `k` — store first index, not
  a count), LC 1590, and any "balanced counts" problem where you map a
  condition onto a residue or a signed running total.
