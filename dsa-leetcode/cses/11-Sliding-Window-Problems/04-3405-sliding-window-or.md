# 04. Sliding Window Or

> **CSES 3405** · [Task page](https://cses.fi/problemset/task/3405)
> **Difficulty** ★★★★☆ · **Pattern** Block prefix/suffix, non-invertible
> **LeetCode cousin** Smallest Subarrays With Maximum Bitwise OR (LC 2411)
> **Harness** BufferedReader is fine — the input is six numbers

---

## 1. The problem

Build the array from a generator, slide a window of exactly `k`
elements, take the **bitwise OR** of each window, and print the XOR of
all those ORs.

**Input.** Line 1: `n k`. Line 2: `x a b c`, with

```
x₁ = x
xᵢ = (a · xᵢ₋₁ + b) mod c        for i = 2 … n
```

**Read it as:** a linear congruential generator; the seed `x₁` is `x`
itself and is *not* reduced mod `c`.

**Output.** One line: the XOR of all `n − k + 1` window ORs.

| Quantity | Bound |
|---|---|
| `n`, window `k` | `1 ≤ k ≤ n ≤ 10⁷` |
| `x`, `a`, `b` | `0 ≤ · ≤ 10⁹` |
| `c` | `1 ≤ c ≤ 10⁹` |
| Limits | 1.00 s, 512 MB |

**Example**

```
Input           Output
8 5             4
3 7 1 11
```

The array is `[3, 0, 1, 8, 2, 4, 7, 6]`. The four window ORs are
`11, 15, 15, 15`, and `11 ⊕ 15 ⊕ 15 ⊕ 15 = 4`.

---

## 2. What is really being asked

**OR is the hostile case.** Problem 01 rolled a sum and problem 03
rolled an XOR because both are *groups* — every element has an
inverse, so you can delete. OR has no inverse: once a bit is set you
cannot tell whether one element set it or five did, so you cannot undo
the element that just left the window.

**OR is not ordered either**, which kills the problem-02 escape hatch:
the monotonic deque works for `min` because a later smaller element
kills an earlier larger one, and OR has no such domination — a
dull-looking value can be the only source of bit 17.

**So stop trying to slide.** The move is to make every window
**decomposable into two pieces you can precompute**. Chop the array
into blocks of exactly `k`. Any window of length `k` then touches at
most two consecutive blocks, and it is precisely *a suffix of one block
followed by a prefix of the next*. Precompute every block suffix-OR and
every block prefix-OR in two linear passes, and each window is one OR
of two lookups.

**The shape.** Fixed-size window over a **non-invertible, idempotent
monoid** — not a shrinking two-pointer, not an order-statistic window.
The same code works verbatim for AND, GCD, min, max or matrix product.

**The window invariant** is not an accumulator at all: for every `l`
the answer is `suf[l] | pre[l+k−1]`, and neither table ever changes
after it is built.

---

## 3. Brute force

Out loud: "for each window start, OR its `k` elements."

**Cost.** Time `O(n · k)`, space `O(n)`.

```
n = 10⁷, k = 5·10⁶
(n − k + 1) · k ≈ 2.5·10¹³ OR operations
Java does ~10⁸ simple ops/s  ⇒  ~250 000 s  ⇒  TLE (limit 1.00 s)
```

**Two near-misses an interviewer will offer you:**

- **Per-bit last-occurrence.** Keep, for each of the 30 bits, the last
  index where it was set; bit `b` is in the window iff that index is
  `≥ i−k+1`. Correct, `O(30n) = 3·10⁸` — ~3 s in Java, still TLE.
- **Sparse table.** `O(1)` per query, `O(n log n)` memory: `10⁷ × 24`
  ints is **960 MB**. Instant MLE against the 512 MB limit.

---

## 4. Optimal approach

Cut the array into blocks of length `k`, aligned at index `0`.

```
k = 5,  n = 8
index    0   1   2   3   4 │  5   6   7
         └──── block 0 ────┘  └ block 1 ┘

         l ──────────────┤│├──────── r = l+k-1
            suf[l]        ││   pre[r]
      (l → block's edge)  ││ (next block's edge → r)
```

**Why exactly one boundary.** Window length `k` equals block length
`k`, so a window can never contain a whole block strictly inside it.
If `l` sits on a boundary the window *is* a block and both lookups
return the same value — harmless, because OR is **idempotent**
(`t | t = t`). That idempotence is what makes the overlap free, and it
is why the trick is stated for OR/AND/min/max and not for sums.

**Worked trace on the sample.**

```
v    = [ 3  0  1  8  2 │  4  7  6 ]        k = 5
suf  = [11 11 11 10  2 │  7  7  6 ]   OR rightwards to block edge
pre  = [ 3  3  3 11 11 │  4  7  7 ]   OR leftwards from block edge

l=0 : suf[0] | pre[4] = 11 | 11 = 11
l=1 : suf[1] | pre[5] = 11 |  4 = 15
l=2 : suf[2] | pre[6] = 11 |  7 = 15
l=3 : suf[3] | pre[7] = 10 |  7 = 15

ans = 11 ⊕ 15 ⊕ 15 ⊕ 15 = 4
```

**Steps.**

1. Generate `v` into an `int[]`.
2. For each block `[s, e)` walk **right to left** accumulating
   `suf[i] = v[i] | v[i+1] | … | v[e−1]`.
3. For each block walk **left to right** accumulating
   `pre[i] = v[s] | … | v[i]`. Write it back into `v` in place — `suf`
   is already built from the original values, so nothing is lost and
   you save 40 MB.
4. For every `l` with `l + k ≤ n`, fold `suf[l] | pre[l+k−1]` into the
   answer.

**Invariant.** After step 3, `suf[i] | pre[j]` equals the OR of
`v[i … j]` for any `i ≤ j` whose gap crosses at most one block edge —
and a length-`k` window always does.

**The other `O(n)` answer: SWAG.** A queue built from two stacks
carrying running aggregates gives amortised `O(1)` push/pop for *any*
associative operation in `O(k)` memory — "sliding window aggregation".
Know it by name; here the block trick wins on constants.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int k = Integer.parseInt(st.nextToken());
        st = new StringTokenizer(br.readLine());
        long x = Long.parseLong(st.nextToken());
        long a = Long.parseLong(st.nextToken());
        long b = Long.parseLong(st.nextToken());
        long c = Long.parseLong(st.nextToken());

        int[] v = new int[n];
        long cur = x;                 // x1 = x, NOT x mod c
        v[0] = (int) cur;
        for (int i = 1; i < n; i++) {
            cur = (a * cur + b) % c;
            v[i] = (int) cur;
        }

        // suf[i] = OR of v[i .. end of i's block]  (blocks size k)
        int[] suf = new int[n];
        for (int s = 0; s < n; s += k) {
            int e = Math.min(s + k, n), acc = 0;
            for (int i = e - 1; i >= s; i--) {
                acc |= v[i];
                suf[i] = acc;
            }
        }
        // v[i] becomes OR of v[start of i's block .. i], in place
        for (int s = 0; s < n; s += k) {
            int e = Math.min(s + k, n), acc = 0;
            for (int i = s; i < e; i++) {
                acc |= v[i];
                v[i] = acc;
            }
        }

        int ans = 0;
        for (int l = 0; l + k <= n; l++) {
            ans ^= suf[l] | v[l + k - 1];  // left tail | right head
        }
        System.out.println(ans);
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 10⁷` |
|---|---|---|---|
| Re-OR each window | `O(n·k)` | `O(n)` | `2.5·10¹³` — TLE |
| Per-bit last index | `O(30n)` | `O(1)` | `3·10⁸` — ~3 s, TLE |
| Sparse table | `O(n log n)` | `O(n log n)` | 960 MB — MLE |
| Block prefix/suffix | `O(n)` | `O(n)` = 80 MB | ~0.17 s — accepted |

---

## 7. Gotchas

- **Build `suf` before you overwrite `v` with `pre`.** The second pass
  is in place; run it first and `suf` silently becomes garbage on the
  big tests only.
- **Blocks must be exactly `k` long, aligned at `0`.** Any other block
  size and a window can contain a whole block strictly inside it, so
  two lookups no longer cover it.
- **The last block is short.** `Math.min(s + k, n)` is load-bearing:
  `n` need not be a multiple of `k`, and that tail block still serves
  as the left-hand piece of windows starting inside it.
- **`k = 1` and `k = n` are both legal**, and degenerate to one
  element per block and one block respectively.
- **Do not reach for the deque.** OR has no domination rule, so the
  problem-02 template is not slow here — it is wrong.
- **`x₁ = x`, unreduced**, and the generator multiply is `long` —
  the two traps every problem in this folder shares.

---

## 8. Interview angle

- The real probe is **"what do you do when the aggregate has no
  inverse?"** Three answers, ranked: block prefix/suffix (`O(n)`, two
  passes); SWAG (`O(n)` amortised, `O(k)` memory, any monoid); sparse
  table (`O(1)` query, `O(n log n)` memory). Listing all three and
  then choosing from the constraints is the senior answer.
- **Expected follow-up:** "make it GCD instead of OR." Nothing
  changes — the block trick needs only associativity, and GCD is
  associative. Only the per-element cost goes from `O(1)` to
  `O(log A)`.
- **Second follow-up:** "now `k` varies per query." The aligned blocks
  die; you move to a sparse table — quote the 960 MB before you agree
  to build one.
- **Transfers to** LC 2411 Smallest Subarrays With Maximum Bitwise OR,
  LC 898 Bitwise ORs of Subarrays (the "at most 30 distinct suffix
  ORs" variant of the same non-invertibility), and LC 1521 Find a
  Value of a Mysterious Function Closest to Target.
