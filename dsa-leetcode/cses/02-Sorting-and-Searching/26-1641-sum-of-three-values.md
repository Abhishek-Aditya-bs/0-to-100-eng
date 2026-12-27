# 26. Sum of Three Values

> **CSES 1641** · [Task page](https://cses.fi/problemset/task/1641)
> **Difficulty** ★★★☆☆ · **Pattern** Sort, fix one, two pointers
> **LeetCode cousin** 3Sum — LC 15
> **Harness** BufferedReader is fine

## 1. The problem

Given an array of `n` integers, find three values at **distinct
positions** whose sum is exactly `x`.

**Input.** First line: `n` and `x`. Second line: `n` integers `a₁ … aₙ`.

**Output.** Three integers — the 1-based positions of the values. Any
valid triple is accepted. If none exists, print `IMPOSSIBLE`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 5000` |
| `x`, `aᵢ` | `1 ≤ x, aᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
4 8
2 7 5 1

Output:
1 3 4
```

Positions `1, 3, 4` hold the values `2, 5, 1`, and `2 + 5 + 1 = 8`.
Positions `2, 3, 4` would give `7 + 5 + 1 = 13`, so they are not a
solution; the judge accepts any triple that works.

## 2. What is really being asked

**`n ≤ 5000` is the statement telling you the answer.** That bound is
far too small for `n log n` to be the target and far too large for
`n³`. The budget table in 00-Java-Toolkit §5 says `n = 5000 ⇒ O(n²)`,
so the problem is "find the `O(n²)` method", not "find the clever one".

**Peel one value off and the rest is 2Sum.** Fix the first element
`aᵢ`. What remains is: does some pair in the array sum to
`need = x − aᵢ`? Solve that in `O(n)` and the whole thing is `O(n²)`.

**Sorting buys you a monotone search direction.** In a sorted array,
a pair sum moves predictably: advance the left pointer and the sum only
grows, retreat the right pointer and it only shrinks. That single
monotonicity is what lets two pointers replace an inner loop — the same
engine that powers every "sorted array + target" problem.

**Sorting destroys the positions, and positions are the output.**
Carry each element's original index along with its value. Packing both
into one `long` keeps the sort primitive (toolkit §4.2), which matters
because `Integer[]` plus a comparator is trap 4.

## 3. Brute force

**The honest first idea.** Three nested loops over `i < j < k`,
checking `aᵢ + aⱼ + aₖ == x`.

**Cost.** Time `O(n³)`, space `O(1)`.

```
n = 5000  ⇒  n³/6 = 2.08·10¹⁰ additions
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

That is roughly 200× over budget — not a constant-factor problem, an
algorithmic one.

**The half-fix that also disappoints.** Fix `i` and `j`, then look up
`x − aᵢ − aⱼ` in a `HashMap<Integer,Integer>` from value to position.
`O(n²)` on paper, but it is toolkit trap 6: `2.5·10⁷` boxed map probes
run at Java's `~10⁷ ops/s` boxing rate, so it lands near `2.5 s`. It is
also fiddly, because the map may return the position of `i` or `j`
themselves and you must exclude that.

The two-pointer version has the same `O(n²)` but does `2.5·10⁷` plain
`long` additions instead of map probes, and the distinctness is free.

## 4. Optimal approach

Sort by value, keeping the original 1-based position attached.

```
  original:  pos 1   2   3   4
             val 2   7   5   1

  sorted  :  val 1   2   5   7
             pos 4   1   3   2
```

Fix the smallest of the three, then sweep the rest from both ends.

```
  i = 0 → fix value 1, need = 8 − 1 = 7

            i   l           r
  values    1   2   5   7        2 + 7 = 9  > 7  ⇒  r--
            i   l       r
  values    1   2   5            2 + 5 = 7  = 7  ⇒  found ✓

  positions of (1, 2, 5) = (4, 1, 3) → print sorted: 1 3 4
```

**Why the pointer moves never skip an answer.** Suppose
`a[l] + a[r] < need`. The array is sorted, so for every `q` with
`l < q ≤ r` we have `a[q] ≤ a[r]`, hence `a[l] + a[q] ≤ a[l] + a[r] <
need`. No partner anywhere in the live window can rescue `a[l]`, so
discarding `l` loses nothing. The mirror argument covers
`a[l] + a[r] > need` and `r--`. Each step retires one index, so the
inner sweep is `O(n)` and it is exhaustive. ∎

**The steps.**

1. Read the array, packing each element as
   `(value << 32) | index` into a `long[]`.
2. `Arrays.sort` the packed array — primitive sort, ordered by value.
3. For `i = 0 … n−3`: set `need = x − value(a[i])`, `l = i+1`,
   `r = n−1`.
4. While `l < r`: compare `value(a[l]) + value(a[r])` against `need`;
   on a hit print the three original positions and stop, else move the
   pointer the comparison indicates.
5. If every `i` is exhausted, print `IMPOSSIBLE`.

**Invariant.** During the sweep for a fixed `i`, every pair inside
`[i+1, n−1]` that has already been discarded provably cannot sum to
`need`, so a solution with this `i` still lies inside `[l, r]`.

**Distinctness is automatic.** `i < l < r` as indices into the sorted
array, and each sorted slot carries exactly one original position, so
the three positions are always different even when the three *values*
are equal.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.StringTokenizer;

public class Main {

    static BufferedReader br = new BufferedReader(
            new InputStreamReader(System.in));
    static StringTokenizer st = new StringTokenizer("");

    static int nextInt() throws IOException {
        while (!st.hasMoreTokens()) {
            st = new StringTokenizer(br.readLine());
        }
        return Integer.parseInt(st.nextToken());
    }

    public static void main(String[] args) throws IOException {
        int n = nextInt();
        long x = nextInt();
        long[] a = new long[n];
        for (int i = 0; i < n; i++) {
            // value in high 32 bits, original index in low 32
            a[i] = ((long) nextInt() << 32) | i;
        }
        Arrays.sort(a);             // primitive sort, by value

        for (int i = 0; i < n - 2; i++) {
            long need = x - val(a[i]);
            int l = i + 1, r = n - 1;
            while (l < r) {
                long s = val(a[l]) + val(a[r]);
                if (s == need) {
                    int[] p = {pos(a[i]), pos(a[l]), pos(a[r])};
                    Arrays.sort(p);
                    System.out.println(
                            p[0] + " " + p[1] + " " + p[2]);
                    return;
                }
                if (s < need) l++;
                else r--;
            }
        }
        System.out.println("IMPOSSIBLE");
    }

    static long val(long p) { return p >>> 32; }   // the value
    static int pos(long p) { return (int) p + 1; } // 1-based index
}
```

There is exactly one line of output, so no `StringBuilder` is needed —
toolkit trap 2 is about `println` *inside a loop*, and this one returns.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 5000 |
|---|---|---|---|
| Triple loop | `O(n³)` | `O(1)` | ~200 s, TLE |
| Double loop + `HashMap` | `O(n²)` boxed | `O(n)` | ~2.5 s, TLE |
| Sort + two pointers | `O(n²)` | `O(n)` | ~0.05 s, clean AC |

## 7. Gotchas

- **The sum overflows `int`.** Three values at `10⁹` reach `3·10⁹`,
  past `Integer.MAX_VALUE = 2 147 483 647`. Even a *pair* reaches
  `2·10⁹`. Keep `x`, `need` and the pair sum as `long` (trap 3).
- **`need` can be negative** — `x` may be `1` while `aᵢ` is `10⁹`. A
  `long` handles it; an unsigned-minded `int` comparison does not.
- **Print positions, not values.** The commonest wrong submission
  prints `2 5 1`. Pack the index into the low 32 bits before sorting,
  then unpack and add 1 for the judge's 1-based numbering.
- **`(long) v << 32` — the cast goes on the operand.** `(long)(v << 32)`
  shifts an `int` by 32, which Java treats as a shift by `0`, silently
  producing `v | i`. The packing trick also needs non-negative keys;
  here `aᵢ ≥ 1`, so it is safe as written (toolkit §4.2).
- **`n < 3` must print `IMPOSSIBLE`, not crash.** With `n = 1` the loop
  bound `i < n - 2` is `i < -1`, so the body never runs and the fall-
  through prints the right thing. Verify rather than assume.
- **Any valid triple passes.** The judge is a special checker, so your
  output may differ from the sample and still be accepted. Sorting the
  three positions before printing is cosmetic, but it makes your local
  diff against the sample clean.

## 8. Interview angle

- **What is probed:** whether you reduce `k`-Sum to `(k−1)`-Sum by
  fixing an element, and whether you can justify the two-pointer moves
  rather than just writing them. State the discard lemma from §4 —
  "if the sum is too small, this left element has no partner at all" —
  and the correctness question is closed.
- **The follow-up they always ask:** "your array is sorted and you
  return positions — how?" Index-carrying is the real skill being
  tested; packing into a `long` is the Java-specific answer and it
  shows you know boxed comparators cost you.
- **The second follow-up:** "make it 4Sum." Fix two elements and two-
  pointer the rest for `O(n³)`, or hash all pair sums for `O(n²)`
  time and `O(n²)` space. The next problem in this folder, Sum of Four
  Values, is exactly that question with `n = 1000`.
- **Transfers to:** LC 15 3Sum, LC 16 3Sum Closest, LC 259 3Sum
  Smaller, LC 18 4Sum, LC 167 Two Sum II. All five are this same
  sorted-plus-two-pointer skeleton with a different acceptance test.
