# 03. Sliding Window Xor

> **CSES 3426** · [Task page](https://cses.fi/problemset/task/3426)
> **Difficulty** ★★☆☆☆ · **Pattern** Prefix XOR, self-inverse aggregate
> **LeetCode cousin** XOR Queries of a Subarray (LC 1310)
> **Harness** BufferedReader is fine — the input is six numbers

---

## 1. The problem

Build the array from a generator, slide a window of exactly `k`
elements, take the **bitwise XOR** of each window, and print the XOR of
all those window XORs.

**Input.** Line 1: `n k`. Line 2: `x a b c`, with

```
x₁ = x
xᵢ = (a · xᵢ₋₁ + b) mod c        for i = 2 … n
```

**Read it as:** a linear congruential generator; the seed `x₁` is `x`
itself and is *not* reduced mod `c`.

**Output.** One line: the XOR of all `n − k + 1` window XORs.

| Quantity | Bound |
|---|---|
| `n`, window `k` | `1 ≤ k ≤ n ≤ 10⁷` |
| `x`, `a`, `b` | `0 ≤ · ≤ 10⁹` |
| `c` | `1 ≤ c ≤ 10⁹` |
| Limits | 1.00 s, 512 MB |

**Example**

```
Input           Output
8 5             0
3 7 1 11
```

The array is `[3, 0, 1, 8, 2, 4, 7, 6]`. The four window XORs are
`8, 15, 8, 15`, and `8 ⊕ 15 ⊕ 8 ⊕ 15 = 0`.

---

## 2. What is really being asked

**XOR is a group operation, and that is the entire answer.** Under
`⊕`, the 30-bit integers form a group where every element is its own
inverse: `a ⊕ b ⊕ b = a`. So "remove the element that left the window"
is the same operation as "add the element that entered".

**The window invariant.** After index `i`, `win` holds
`v[i−k+1] ⊕ … ⊕ v[i]`. Sliding one step is two XORs: one for the
arrival, one for the departure.

**The shape.** Fixed-size window with an **invertible** aggregate —
the same shape as problem 01, only with `+`/`−` replaced by `⊕`/`⊕`.
It is not a shrinking two-pointer and not an order-statistic window,
so no deque, no heap, no multiset. The whole taxonomy question is
*"can I undo an element?"*, and here the answer is a loud yes.

**Contrast with the neighbours.** Problem 02 needs a monotonic deque
because `min` has no inverse. Problem 04 needs block decomposition
because `OR` has no inverse. This file is here so you feel the
difference rather than memorise three templates.

---

## 3. Brute force

Out loud: "for each window start, XOR its `k` elements."

**Cost.** Time `O(n · k)`, space `O(n)`.

```
n = 10⁷, k = 5·10⁶
(n − k + 1) · k ≈ 2.5·10¹³ XOR operations
Java does ~10⁸ simple ops/s  ⇒  ~250 000 s  ⇒  TLE (limit 1.00 s)
```

Because `k` can be `n/2`, this is not a "small constant" loss — it is
seven orders of magnitude. There is no tuning that rescues it.

---

## 4. Optimal approach

Roll one accumulator. XOR the arriving element in, XOR the departing
element in again — the second XOR cancels its first contribution.

```
a ⊕ b        =  the pair mixed together
a ⊕ b ⊕ b    =  a          ← b has been erased
```

**Read it as:** XOR-ing the same value twice is the identity, so a
single `^=` both inserts and deletes.

```
v = [3, 0, 1, 8, 2, 4, 7, 6]       n = 8,  k = 5

i=4   win = 3⊕0⊕1⊕8⊕2 = 8                    emit  8
      ┌──────────────┐
      │ 3  0  1  8  2│ 4  7  6
      └──────────────┘
i=5   win = 8 ⊕ 4(in) ⊕ 3(out)   = 15        emit 15
         ┌──────────────┐
       3 │ 0  1  8  2  4│ 7  6
         └──────────────┘
i=6   win = 15 ⊕ 7(in) ⊕ 0(out)  =  8        emit  8
i=7   win =  8 ⊕ 6(in) ⊕ 1(out)  = 15        emit 15

ans = 8 ⊕ 15 ⊕ 8 ⊕ 15 = 0
```

**Steps.**

1. Generate `v[i]` into an `int[]`. The multiply `a · v[i−1]` reaches
   `10¹⁸`, so the recurrence runs in `long`; the stored value is
   `< 10⁹ < 2³⁰` and fits an `int`.
2. Sweep `i` from `0`. Do `win ^= v[i]`.
3. If `i ≥ k`, do `win ^= v[i−k]` — the departing element cancels out.
4. If `i ≥ k−1`, fold `win` into `ans`.

**Invariant.** At the bottom of iteration `i`, `win` is the XOR of
`v[max(0, i−k+1) … i]`.

### The `O(1)`-memory version

Let `P[j] = v[0] ⊕ … ⊕ v[j−1]` be the prefix XOR, `P[0] = 0`. Then a
window is `P[l+k] ⊕ P[l]`, and the whole answer is

```
ans = ⊕ over l of (P[l+k] ⊕ P[l])
    = (⊕ P[j] for j in [k, n]) ⊕ (⊕ P[j] for j in [0, n−k])
```

**Read it as:** every prefix value that lands in *both* index ranges is
XOR-ed twice and vanishes. Only the indices in exactly one range
survive — so you never need the array at all.

```
int pre = 0, ans = 0;                 // pre = P[j]
long cur = x;
for (int j = 0; j <= n; j++) {
    if ((j >= k) ^ (j <= n - k)) ans ^= pre;
    if (j < n) {
        pre ^= (int) cur;
        if (j + 1 < n) cur = (a * cur + b) % c;
    }
}
```

This runs in 64 MB of heap instead of 512 and is measurably faster.
Keep it in your pocket for the "reduce the memory" follow-up; the
`int[]` version in section 5 is the one to write first.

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

        int win = 0, ans = 0;
        for (int i = 0; i < n; i++) {
            win ^= v[i];                    // element enters right
            if (i >= k) win ^= v[i - k];     // xor is its own inverse
            if (i >= k - 1) ans ^= win;      // window is full
        }
        System.out.println(ans);
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 10⁷` |
|---|---|---|---|
| Re-XOR each window | `O(n·k)` | `O(n)` | `2.5·10¹³` — TLE |
| Rolling XOR + `int[]` | `O(n)` | `O(n)` = 40 MB | ~0.16 s — accepted |
| Prefix-XOR cancellation | `O(n)` | `O(1)` | ~0.13 s — accepted |

---

## 7. Gotchas

- **`win` stays an `int` — deliberately.** XOR never produces a value
  wider than its widest input, so `int` is provably safe here. Do not
  copy the `long` from problem 01 by reflex; know *why* each one is
  what it is.
- **The departure threshold is `i >= k`, the emit threshold is
  `i >= k-1`.** They differ by one and mean different things: the
  first window is complete one step before anything has to leave.
- **`x₁ = x`, unreduced.** The sample has `x = 3 < c = 11`, so a
  wrongly modded seed still prints `0` and you ship a wrong answer.
- **The generator multiply must be `long`.** `a` and `x` both reach
  `10⁹`; `int` arithmetic overflows before `mod c` ever runs.
- **`(j >= k) ^ (j <= n - k)` in the `O(1)` variant is XOR on
  booleans, not on ints.** Java allows `^` on `boolean` and it means
  "exactly one" — which is precisely the cancellation rule. Writing
  `||` there is a silent wrong answer.
- **No deque here.** Reaching for the monotonic deque from problem 02
  is the classic pattern-matching error: it exists to track candidates
  for a non-invertible aggregate, and XOR has no candidates.

---

## 8. Interview angle

- The probe is **algebraic literacy**: "what structure does this
  operation have?" Sum is a group (inverse = negation), XOR is a group
  where every element is its own inverse, min/max/OR/AND/GCD are only
  semigroups. Naming that fork immediately is the senior signal.
- **Expected follow-up:** "do it in `O(1)` extra memory." The prefix-
  XOR cancellation in section 4 is the answer, and it is the same
  telescoping move as `P[r+1] − P[l]` for sums.
- **Second follow-up:** "count the windows whose XOR equals `t`."
  That becomes prefix XOR plus a hash map on `P[j] ⊕ t` — LC 1442 and
  LC 560's XOR sibling. Note the toolkit's trap 6: at `n = 10⁷` a
  `HashMap<Integer,Integer>` is an order of magnitude too slow.
- **Transfers to** LC 1310 XOR Queries of a Subarray, LC 1442 Count
  Triplets That Can Form Two Arrays of Equal XOR, and LC 1734 Decode
  XORed Permutation — all built on the same involution.
