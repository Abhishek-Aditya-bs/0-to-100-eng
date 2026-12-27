# 01. Hidden Integer

> **CSES 3112** · [Task page](https://cses.fi/problemset/task/3112)
> **Difficulty** ★★☆☆☆ · **Pattern** Interactive binary search on value
> **LeetCode cousin** Guess Number Higher or Lower (LC 374)
> **Harness** BufferedReader + flush every line — never the FastIO buffer

## 1. The problem

A grader is holding a secret integer `x`. You never see it. You may
print a number `y` and the grader tells you whether `y < x`. Find `x`
using at most 30 such questions, then announce it and exit.

**Input** — nothing up front. You speak first.

**Output** — lines of one of two shapes:

- `? y` with `1 ≤ y ≤ 10⁹` — grader replies `YES` if `y < x`, else `NO`
- `! x` — your final answer. Terminate immediately after printing it.

| Constraint | Value |
|---|---|
| Hidden value | `1 ≤ x ≤ 10⁹` |
| Questions of type `?` | at most **30** |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example** (the official sample transcript; your lines are `?`/`!`,
the grader's are `YES`/`NO`):

```
? 3
YES
? 6
YES
? 7
NO
! 7
```

`3 < 7` and `6 < 7` so both answers are `YES`; `7 < 7` is false so the
third is `NO`, which pins `x` to exactly 7.

## 2. What is really being asked

**This is LC 374 with the comparison inverted and a hard query cap.**
The oracle is a monotone predicate: `p(y) = (y < x)` is true for every
`y` below `x` and false from `x` upward. One `true → false` boundary,
which is the entire definition of a binary-searchable predicate.

**The cap is the real statement.** `⌈log₂(10⁹)⌉ = 30`. The problem is
not "find `x`", it is "find `x` with zero wasted questions". Any scheme
that discards less than half the candidates on some answer will fail
the largest test, and it will fail it silently — the grader just stops
listening after question 31.

**The second real statement is the flush.** An interactive grader is a
pipe, not a file. If your bytes sit in a buffer waiting for the program
to end, the grader waits for a question that never arrives and you get
*idleness limit exceeded* — which looks nothing like a wrong answer and
wastes an hour of debugging.

## 3. Brute force

**The honest first idea.** Ask `? 1`, `? 2`, `? 3`, … The first `NO`
comes at `y = x`, because `NO` means `y ≥ x` and every smaller `y` said
`YES`. Announce that `y`.

**Cost.** Time `O(x)` queries, space `O(1)`.

```
x can be 10⁹  ⇒  10⁹ questions in the worst case
budget         = 30 questions
over budget by ≈ 3.3 × 10⁷ ×   ⇒  hopeless
```

**Read it as:** the linear scan needs thirty-three million times more
questions than you are allowed, so the gap is not a constant-factor
problem — it is the whole problem.

**The near-miss variant worth naming.** Doubling (`1, 2, 4, 8, …` to
bracket `x`, then binary search inside) costs `30 + 30 = 60` questions:
it is asymptotically right and still fails. When the bound is already
known, spending questions to discover it is pure waste.

## 4. Optimal approach

Keep a closed interval `[lo, hi]` that provably contains `x`. Ask about
its midpoint and delete the half that the answer rules out.

```
        lo                mid                     hi
        ├─────────────────┼──────────────────────┤
        1                                      10⁹

  "? mid"  →  YES  means  mid < x   ⇒   x lives in [mid+1, hi]
                              ┌─────────────────┐
                              mid+1            hi

  "? mid"  →  NO   means  mid >= x  ⇒   x lives in [lo, mid]
        ┌─────────────────┐
        lo              mid
```

1. Start `lo = 1`, `hi = 10⁹`.
2. While `lo < hi`: let `mid = lo + (hi - lo)/2` (floor).
3. Ask `? mid`. On `YES` set `lo = mid + 1`; on `NO` set `hi = mid`.
4. When `lo == hi` that single value is `x`. Print `! lo`.

**Invariant.** `lo ≤ x ≤ hi` holds before and after every question, and
`hi - lo` strictly decreases, so the loop terminates at `lo == x`.

**Why `NO` keeps `mid` but `YES` drops it.** `NO` is `mid ≥ x`, so
`mid` is still a candidate — `hi = mid`, not `mid - 1`. `YES` is
`mid < x`, so `mid` is excluded — `lo = mid + 1`. Writing `hi = mid - 1`
here is the classic off-by-one and it loses the answer whenever
`x == mid`.

**The budget, proved.** Let `W = hi - lo + 1`. With `mid` the floor
midpoint, `YES` leaves `⌈(W-1)/2⌉` and `NO` leaves `⌈W/2⌉`, so after
`k` questions `W ≤ ⌈10⁹ / 2ᵏ⌉`.

```
2²⁹ =   536 870 912  <  10⁹   ⇒  29 questions can leave 2 candidates
2³⁰ = 1 073 741 824  >  10⁹   ⇒  30 questions always leave exactly 1
```

**Read it as:** 30 is not a comfortable budget, it is the exact
ceiling — the problem setter sized it so that only a true halving fits.

- `⌈ ⌉` — round up to the next integer
- `W` — the number of values still possible for `x`

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static BufferedReader in = new BufferedReader(
            new InputStreamReader(System.in));

    // one query: print, FLUSH, read one line
    static boolean ask(int y) throws IOException {
        System.out.println("? " + y);
        System.out.flush();          // omit this -> idle limit
        return "YES".equals(in.readLine().trim());
    }

    public static void main(String[] args) throws IOException {
        int lo = 1, hi = 1_000_000_000;   // x is in [lo, hi]
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2; // cannot overflow
            if (ask(mid)) lo = mid + 1;   // mid < x
            else hi = mid;                // mid >= x
        }
        System.out.println("! " + lo);
        System.out.flush();
    }
}
```

**How this was verified.** Interactive problems cannot be sample-diffed,
so the check is a local interactor: a script that plays the grader,
answers `YES`/`NO` from a chosen `x`, refuses out-of-range `y`, and
aborts on question 31. Run against `x ∈ {1, 2, 3, 7, 2²⁹, 2²⁹+1,
10⁹-1, 10⁹}` plus 40 random values — all 48 recovered correctly, worst
case exactly **30** questions.

**The flush rule, measured.** `System.out` is a `PrintStream` built
with autoflush on, so `System.out.println` really does reach the pipe
immediately. But the toolkit's `FastIO` (`00-Java-Toolkit.md` §3)
accumulates into a `StringBuilder` and writes once at the end — use it
here and the grader hears nothing, ever. The same is true of any
`PrintWriter` wrapped around a `BufferedWriter`: a local test of that
exact shape deadlocked with no output after 4 seconds. Write the
explicit `flush()` anyway; it costs nothing and it survives the day you
swap the writer.

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Linear scan `? 1, ? 2, …` | `O(x)` = 10⁹ queries | `O(1)` | budget blown ~3·10⁷× |
| Double, then search | `2⌈log₂ x⌉` = 60 | `O(1)` | budget blown 2× |
| Binary search `[1, 10⁹]` | `⌈log₂ 10⁹⌉` = **30** | `O(1)` | accepted, exactly at cap |

Wall-clock time is irrelevant here: 30 round trips is microseconds of
compute. The only budgets that exist are the query cap and the idleness
timer.

## 7. Gotchas

- **`hi = mid`, never `mid - 1`.** `NO` means `mid ≥ x`, so `mid` is
  still a live candidate. `mid - 1` deletes the answer on the test
  where `x` is exactly the midpoint.
- **Never `FastIO` here.** The `StringBuilder` harness from the toolkit
  is exactly wrong for interactive problems: one flush at exit, and the
  grader is already gone. Same for any `BufferedWriter`.
- **Never `Scanner` either** — not for speed this time, but because a
  `Scanner` blocked on `nextLine()` while your output is buffered is
  the deadlock above wearing a different hat.
- **Start `hi` at 10⁹, not `Integer.MAX_VALUE`.** A `y` above 10⁹ is an
  illegal query and the grader rejects the whole run, even though 30
  questions would still have sufficed.
- **Trim the reply.** A stray `\r` from a Windows-style line ending
  makes `"YES".equals(line)` false, and you silently binary-search the
  wrong half. Compare with `trim()` or test `line.startsWith("Y")`.
- **Print `! x` exactly once and stop.** Anything printed after the
  answer — a stray debug line — is read as another query and fails.

## 8. Interview angle

- **The probe an interviewer actually wants** is "how many questions do
  you need, and prove it". Answer `⌈log₂ N⌉` and show the halving
  recurrence; being able to say *29 is not enough because 2²⁹ < 10⁹* is
  what separates a memorised template from understanding.
- **The standard follow-up** is a lying or noisy oracle: "what if the
  grader may answer one question wrongly?" That is Rényi–Ulam searching,
  and the honest answer is that you need redundancy — repeat each
  question, or binary-search over a code with distance 3 — which costs
  a constant factor more questions.
- **The other follow-up** is unbounded `x`: bracket with doubling first
  (`1, 2, 4, …`), then binary-search the bracket, for `2⌈log₂ x⌉`
  total. That is exactly the "search in a sorted array of unknown size"
  interview question.
- **Transfers to** every LeetCode *binary search on the answer*
  problem — LC 374, LC 278 First Bad Version, LC 410 Split Array
  Largest Sum. In all of them the real work is naming the monotone
  predicate and deciding which side keeps the midpoint.
