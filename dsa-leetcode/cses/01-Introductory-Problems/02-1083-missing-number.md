# 02. Missing Number

> **CSES 1083** · [Task page](https://cses.fi/problemset/task/1083)
> **Difficulty** ★☆☆☆☆ · **Pattern** Invariant of the whole set
> **LeetCode cousin** Missing Number (LC 268) — literally the same
> problem, 0-indexed
> **Harness** BufferedReader is fine

---

## 1. The problem

You are given all the numbers `1, 2, …, n` except one of them, in
arbitrary order. Find the one that is missing.

**Input.** First line: the integer `n`. Second line: `n − 1` distinct
numbers, each between `1` and `n`.

**Output.** Print the missing number.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 2·10⁵` |
| Numbers given | exactly `n − 1`, all distinct |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5
2 3 1 5

Output
4
```

`n = 5`, so the full set is `{1,2,3,4,5}`. The line lists `1, 2, 3, 5`
— every element except `4`.

---

## 2. What is really being asked

**Stop thinking about searching.** The instinct is "look for the gap",
which makes you sort or build a lookup. But you were told the exact
multiset the input *should* have been — `{1, 2, …, n}` — and you were
given all of it but one element. That is not a search problem, it is a
bookkeeping problem.

**Pick any function that summarises a whole set and can be inverted
for one element.** Sum works: the missing value is
`sum(1..n) − sum(given)`. XOR works too and never overflows. Both run
in one pass with `O(1)` extra memory.

**The real difficulty is arithmetic range, not logic.** With
`n = 2·10⁵` the total `n(n+1)/2` is about `2·10¹⁰`, ten times past
`Integer.MAX_VALUE`. Trap 3 in the toolkit, and the most common wrong
answer on this problem by a wide margin.

**This is the CP version of a reconciliation job** — the kind where
you compare an expected control total against the sum you actually
received and the difference tells you exactly what got dropped.

---

## 3. Brute force

**The honest first idea, said out loud.** "Load the given numbers into
a set. Then walk `i` from `1` to `n` and print the first `i` the set
does not contain." That is correct, and in an interview it is a fine
opening — but it is not the cheapest thing available, and it is one
allocation away from a real problem.

**Cost.** Time `O(n)` with a `HashSet<Integer>`, space `O(n)` — and
every one of the `2·10⁵` elements is boxed into an `Integer` object.
Toolkit traps 6 and 7 both apply.

The genuinely bad version is the one without any lookup structure:

```
for each candidate i in 1..n:
    scan all n-1 given numbers
n = 2·10⁵  ⇒  n² = 4·10¹⁰ operations
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the nested scan does forty billion comparisons, which
needs about four hundred seconds — four hundred times the budget.

- `10⁸ ops/s` — the toolkit's Java budget for array-only loops

A `boolean[n + 1]` marker array fixes the time (`O(n)`) and the boxing,
and it is a perfectly respectable answer. It still costs `O(n)` memory
that the set-invariant trick does not need.

---

## 4. Optimal approach

Add the numbers you were given, subtract from the total the full set
would have had. The difference is the missing element.

```
 full set 1..n   ┌───┬───┬───┬───┬───┐
                 │ 1 │ 2 │ 3 │ 4 │ 5 │   total = 15
                 └───┴───┴───┴───┴───┘
 given, shuffled ┌───┬───┬───┬───┬───┐
                 │ 2 │ 3 │ 1 │ 5 │   │   sum   = 11
                 └───┴───┴───┴───┴───┘
                                  ▼
                        15 − 11 = 4  ← answer
```

**Where the total comes from.** Do not memorise it, derive it — write
the sum forwards and backwards and add the two rows:

```
S   =   1   +   2   + … + (n-1) +   n
S   =   n   + (n-1) + … +   2   +   1
-----------------------------------------
2S  = (n+1) + (n+1) + … + (n+1) + (n+1)
2S  = n · (n+1)
S   = n · (n+1) / 2
```

**Read it as:** pairing the first term with the last, the second with
the second-last, and so on gives `n` identical pairs each worth
`n + 1`, and that double-counts the sum, so halve it.

- `S` — the total `1 + 2 + … + n`
- the product `n · (n+1)` is always even (one of the two is even), so
  the division is exact and there is no rounding to worry about

Check it on the sample: `n = 5 ⇒ 5 · 6 / 2 = 15`, and
`1+2+3+4+5 = 15`. ✓

**The steps.**

1. Read `n`. Compute `total = (long) n * (n + 1) / 2`.
2. Read the `n − 1` numbers, accumulating into a `long sum`.
3. Print `total − sum`.

**Invariant.** After reading `k` of the given numbers, `sum` equals the
sum of exactly those `k` values, so at `k = n − 1` the quantity
`total − sum` is the single unread element and nothing else.

**The XOR variant.** Since `x ^ x = 0` and XOR is commutative,
XOR-ing `1..n` together with all the given numbers cancels every
present value in pairs and leaves the missing one. It needs no `long`
and cannot overflow — a strong answer to the "what if the values were
near `Long.MAX_VALUE`?" follow-up.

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
        int n = Integer.parseInt(br.readLine().trim());

        // cast BEFORE multiplying: n*(n+1) overflows int
        long total = (long) n * (n + 1) / 2;

        long sum = 0;
        StringTokenizer st = new StringTokenizer(br.readLine());
        for (int i = 0; i < n - 1; i++) {
            sum += Integer.parseInt(st.nextToken());
        }

        System.out.println(total - sum);
    }
}
```

**XOR variant** — same I/O, replace the arithmetic:

```java
int x = 0;
for (int i = 1; i <= n; i++) x ^= i;
for (int i = 0; i < n - 1; i++) {
    x ^= Integer.parseInt(st.nextToken());
}
System.out.println(x);   // no long, no overflow, ever
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Scan per candidate | `O(n²)` | `O(n)` | TLE (~400 s) |
| `HashSet` lookup | `O(n)` | `O(n)` boxed | Passes, wasteful |
| `boolean[]` marks | `O(n)` | `O(n)` | Accepted |
| Sum difference | `O(n)` | `O(1)` | **Accepted**, best |

---

## 7. Gotchas

- **Cast before you multiply.** `(long) (n * (n + 1) / 2)` is still
  wrong: the multiplication happens in `int` first and wraps. At
  `n = 2·10⁵`, `n·(n+1) = 4.00002·10¹⁰`, about 18× past
  `Integer.MAX_VALUE`. Write `(long) n * (n + 1) / 2`.
- **The running sum needs `long` too.** The given values add up to
  nearly `2·10¹⁰`, so `int sum` overflows even if `total` is right.
- **`n = 2` is the smallest legal case.** The second line then holds
  exactly one number. Loops written as `for (i = 0; i < n - 1; i++)`
  handle it; loops written against `n` read a token that is not there.
- **Do not sort and look for the gap.** It works, but it is
  `O(n log n)` and it needs the array in memory — strictly worse than
  one accumulator on every axis.
- **`Scanner` will TLE.** Two hundred thousand tokens through
  `Scanner`'s regex path is toolkit trap 1.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you reach for a set or for
  an invariant. Both are `O(n)` time, but the invariant is `O(1)`
  space, and articulating *why* ("I was told the exact multiset the
  data should form, so I only need a checksum of it") is the signal
  they are listening for.
- **The follow-up they ask next.** "Two numbers are missing." Now one
  equation is not enough — you need two independent ones: the sum
  *and* the sum of squares, or XOR plus a split on the lowest set bit
  of that XOR. That is LC 260, Single Number III, and it is the real
  test; this problem is the warm-up.
- **The other follow-up.** "The array is read-only and you have `O(1)`
  memory but the numbers are `1..n` with one duplicate instead."
  Different animal: that is Floyd cycle detection on the index graph,
  LC 287.
- **Where the pattern transfers.** Any "expected total vs actual
  total" reconciliation, and the whole XOR-cancellation family:
  LC 136, LC 137, LC 268, LC 389.
