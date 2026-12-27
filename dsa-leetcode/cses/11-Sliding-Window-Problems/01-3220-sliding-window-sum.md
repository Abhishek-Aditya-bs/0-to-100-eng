# 01. Sliding Window Sum

> **CSES 3220** · [Task page](https://cses.fi/problemset/task/3220)
> **Difficulty** ★★☆☆☆ · **Pattern** Fixed window, invertible aggregate
> **LeetCode cousin** Maximum Average Subarray I (LC 643)
> **Harness** BufferedReader is fine — the input is six numbers

---

## 1. The problem

You are given `n` and `k`, and four generator parameters. The array is
not listed in the input; you build it yourself. Slide a window of
exactly `k` elements from left to right, take the sum of each window,
and print the XOR of all those sums.

**Input.** Line 1: `n k`. Line 2: `x a b c`. The array is

```
x₁ = x
xᵢ = (a · xᵢ₋₁ + b) mod c        for i = 2 … n
```

**Read it as:** a linear congruential generator — multiply the previous
value by `a`, add `b`, wrap at `c`. The very first value is `x` itself,
**not** `x mod c`.

**Output.** One line: the XOR of all `n − k + 1` window sums.

| Quantity | Bound |
|---|---|
| `n`, window `k` | `1 ≤ k ≤ n ≤ 10⁷` |
| `x`, `a`, `b` | `0 ≤ · ≤ 10⁹` |
| `c` | `1 ≤ c ≤ 10⁹` |
| Limits | 1.00 s, 512 MB |

**Example**

```
Input           Output
8 5             12
3 7 1 11
```

The generator gives `[3, 0, 1, 8, 2, 4, 7, 6]`. The four windows of
size 5 sum to `14, 15, 22, 27`, and `14 ⊕ 15 ⊕ 22 ⊕ 27 = 12`.

---

## 2. What is really being asked

**The generator is the point, not a detail.** At `n = 10⁷` an explicit
array would be a 70 MB input file, so CSES hands you a recurrence
instead. That removes I/O from the problem entirely and leaves exactly
one thing being measured: how many machine operations your inner loop
costs per element. This whole category is a constant-factor exam.

**The window invariant.** After you have processed index `i`, the
variable `win` holds the sum of `v[i−k+1 … i]` — nothing more, nothing
less. Everything else falls out of maintaining that one sentence.

**The shape.** This is the **fixed-size window** shape, the simplest of
the three. It is not a shrinking two-pointer (there is no predicate to
satisfy) and it is not a two-heap order-statistic window (you want a
sum, not a rank). Sum belongs to the friendly class of **invertible**
aggregates: you can undo an element. That is what makes `O(1)` sliding
possible here and impossible for OR in problem 04.

**The XOR at the end** is just a checksum. It forces you to compute all
`n − k + 1` sums instead of printing a shortcut, and it keeps the
output one line long.

---

## 3. Brute force

The honest first sentence in an interview: "for each of the `n − k + 1`
window starts, walk the `k` elements and add them up."

**Cost.** Time `O(n · k)`, space `O(n)`.

```
n = 10⁷, k = 5·10⁶
(n − k + 1) · k ≈ 5·10⁶ × 5·10⁶ = 2.5·10¹³ additions
Java does ~10⁸ simple ops/s  ⇒  ~250 000 s  ⇒  TLE by 10⁵×
```

**The middle step everyone reaches for next** is prefix sums:
`win = P[i+1] − P[i−k+1]`. That is `O(n)` time and correct, but `P`
must be `long[]` (a prefix over `10⁷` values of `10⁹` reaches `10¹⁶`),
and `long[10⁷]` is **80 MB on top of the 40 MB array**. It fits, but it
buys nothing — the rolling version below is the same `O(n)` with one
scalar instead of 80 MB.

---

## 4. Optimal approach

Keep one running sum. When the window advances one step, exactly one
element enters on the right and exactly one leaves on the left.

```
v = [3, 0, 1, 8, 2, 4, 7, 6]        n = 8,  k = 5

i=4   ┌──────────────┐
      │ 3  0  1  8  2│ 4  7  6      win = 14   (first full window)
      └──────────────┘
i=5      ┌──────────────┐
       3 │ 0  1  8  2  4│ 7  6      win = 14 − 3 + 4 = 15
         └──────────────┘
i=6         ┌──────────────┐
       3  0 │ 1  8  2  4  7│ 6      win = 15 − 0 + 7 = 22
            └──────────────┘
i=7            ┌──────────────┐
       3  0  1 │ 8  2  4  7  6│     win = 22 − 1 + 6 = 27
               └──────────────┘

ans = 14 ⊕ 15 ⊕ 22 ⊕ 27 = 12
```

**Steps.**

1. Generate `v[0] = x`, then `v[i] = (a·v[i−1] + b) mod c` into an
   `int[]`. Every value is `< 10⁹ < 2³⁰`, so `int` storage is safe, but
   the multiply `a · v[i−1]` reaches `10¹⁸` and must be done in `long`.
2. Sweep `i` from `0` to `n−1`. Add `v[i]` to `win`.
3. If `i ≥ k`, subtract `v[i−k]` — that element just fell out.
4. If `i ≥ k−1`, the window is full: fold `win` into the answer with
   XOR.

**Invariant.** At the bottom of iteration `i`, `win` equals
`v[max(0, i−k+1)] + … + v[i]`; once `i ≥ k−1` that range is exactly `k`
wide.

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
            cur = (a * cur + b) % c;  // a*cur <= 1e18, needs long
            v[i] = (int) cur;
        }

        long win = 0, ans = 0;
        for (int i = 0; i < n; i++) {
            win += v[i];                   // element enters right
            if (i >= k) win -= v[i - k];    // element leaves left
            if (i >= k - 1) ans ^= win;     // window is full
        }
        System.out.println(ans);
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 10⁷` |
|---|---|---|---|
| Re-sum each window | `O(n·k)` | `O(n)` | `2.5·10¹³` ops — TLE |
| Prefix sums `long[]` | `O(n)` | `O(n)` + 80 MB | Passes, wasteful |
| Rolling sum | `O(n)` | `O(n)` = 40 MB | ~0.15 s — accepted |

---

## 7. Gotchas

- **`win` and `ans` must be `long`.** A window sum reaches
  `k · 10⁹ = 10¹⁶`. An `int` wraps at `2.1·10⁹` and you get a wrong
  answer with no crash.
- **`x₁ = x`, not `x mod c`.** The statement seeds the sequence with
  `x` verbatim, and `x` may exceed `c`. Modding the seed passes the
  sample (there `3 < 11`) and fails the real tests.
- **Do the generator multiply in `long`.** `a` and `x` both reach
  `10⁹`; `int` multiplication silently overflows before the `mod c`.
- **`i >= k` subtracts, `i >= k-1` emits.** Two different thresholds,
  one apart. Swapping them drops the first window or double-subtracts.
- **`k = n` is legal**, and so is `k = 1`. Both produce exactly one and
  exactly `n` windows; the loop above handles them without a branch.
- **Do not build a `long[]` prefix array.** `long[10⁷]` plus
  `int[10⁷]` is 120 MB of live heap and buys nothing.

---

## 8. Interview angle

- The probe is **"can you make the window update `O(1)`?"** The answer
  is always the same question back: *is this aggregate invertible?*
  Sum, count and XOR are. Min, max, OR, AND and GCD are not — and that
  fork is the whole of problems 02 and 04 in this folder.
- **Expected follow-up:** "now make it a maximum, not a sum." That is
  problem 02 and it needs a monotonic deque. The interviewer is
  checking whether you reach for the deque or try to patch the rolling
  sum.
- **Second follow-up:** "what if `k` also changes per query?" Then you
  are back to prefix sums, which answer any `[l, r]` in `O(1)`. Knowing
  when the 80 MB array is worth it is the real skill.
- **Transfers to** LC 643 Maximum Average Subarray I, LC 1343 Number of
  Sub-arrays of Size K With Average ≥ Threshold, and LC 2090 K Radius
  Subarray Averages — all the identical loop with a different emit.
