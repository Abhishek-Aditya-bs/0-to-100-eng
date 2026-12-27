# 00 — The Java Toolkit for CSES

> **Where this sits.** Read this once, before any problem file. Every
> solution in this folder assumes the I/O harness and the JVM facts on
> this page. The per-problem files show only the algorithm; they do not
> re-derive the plumbing.

---

## 1. The judge, precisely

Verified against the CSES how-to page, **as of September 2026**:

| Property | Value |
|---|---|
| Java version | **Java 11** (11.0.30) |
| Source size cap | 128 kB, all languages |
| Typical time limit | **1.00 s** (a few problems get 2–3 s) |
| Typical memory limit | **512 MB** |
| I/O | stdin → stdout, nothing else |

> **Key idea.** CSES gives Java **the same time limit as C++**. There is
> no 2× multiplier the way Codeforces has. That single fact is what
> makes Java on CSES its own skill, separate from knowing the algorithm.

**Consequence.** A correct `O(n log n)` algorithm written with
`Scanner` and `System.out.println` in a loop will TLE on inputs of
`n = 2·10⁵`. The algorithm is not the bottleneck — the I/O is. Fix the
I/O first, then worry about constants.

---

## 2. The class name

CSES compiles whatever you paste and runs the class holding `main`.
Every solution in this folder uses:

```java
public class Main { ... }
```

Keep it `Main`. It works on CSES, on Codeforces, and on every other
judge, so there is one less thing to remember under pressure.

---

## 3. The I/O harness — paste this, always

This is the `DataInputStream` byte-level reader. It is the fastest
practical Java input path on CSES: it reads a 64 kB block at a time and
parses integers byte by byte, never allocating a `String` and never
touching `Scanner`'s regex machinery.

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        // ... solve ...
        io.println(n);
        io.flush();      // MANDATORY — nothing prints w/o it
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

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        String next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            return t.toString();
        }

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }
        void println()         { sb.append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

**Read it as:** one 64 kB byte buffer feeds a hand-rolled integer
parser; all output accumulates in one `StringBuilder` and is written in
a single syscall at the end.

- `ptr`, `len` — cursor and valid length inside `buf`
- `c <= ' '` — a cheap "is this whitespace" test, because space (32),
  newline (10), and carriage return (13) are all `≤ 32`
- `c >= '0'` — the digit loop terminator; any delimiter byte is `< 48`

> **Java dev note.** This is exactly what `BufferedInputStream` does for
> you in Spring's `StreamUtils`, minus the virtual dispatch and the
> `String` allocation. You are hand-inlining the hot path — the same
> instinct as replacing a `Stream.collect` with a primitive `for` loop
> in a tight service method.

### 3.1 When the cheaper harness is fine

For problems with tiny input (`n ≤ 10⁵`, a handful of lines), this is
shorter and still safe:

```java
BufferedReader br = new BufferedReader(
        new InputStreamReader(System.in));
StringTokenizer st = new StringTokenizer(br.readLine());
int n = Integer.parseInt(st.nextToken());
```

Each problem file states which harness it needs. When a file says
**"FastIO required"**, `BufferedReader` will TLE on the largest test.

---

## 4. The seven ways Java loses on CSES

| # | Trap | Fix |
|---|---|---|
| 1 | `Scanner` | `FastIO` above |
| 2 | `println` in a loop | one `StringBuilder`, one flush |
| 3 | `int` overflow | `long` for any sum over `n ≥ 10⁵` |
| 4 | `Integer[]` + `Arrays.sort` | sort `int[]`, or sort pairs as `long` |
| 5 | Recursive DFS on `n = 2·10⁵` | explicit stack, or a big-stack thread |
| 6 | `HashMap<Integer,Integer>` in a hot loop | `int[]` when the key range is known |
| 7 | Autoboxing in a `PriorityQueue` | store packed `long`s, decode on poll |

### 4.1 Trap 3 in detail — overflow

`int` holds up to `2 147 483 647` ≈ `2.1·10⁹`. A sum of `2·10⁵`
elements each up to `10⁹` reaches `2·10¹⁴`. That is not close.

```
max int     = 2 147 483 647            (~2.1 × 10⁹)
n · a_max   = 2·10⁵ × 10⁹ = 2 × 10¹⁴  (overflows ~10⁵×)
```

**Read it as:** whenever the statement lets values reach `10⁹` and `n`
reach `10⁵`, every accumulator, every prefix sum, and every binary
search bound is a `long`. No exceptions.

### 4.2 Trap 4 in detail — sorting

`Arrays.sort(int[])` uses dual-pivot quicksort: `O(n log n)` with tiny
constants, but it has an **adversarial worst case** and CSES does let
people hack. `Arrays.sort(Integer[])` uses TimSort (safe against
adversarial input) but boxes every element.

The competitive-programming answer is to keep primitives and destroy
the adversary's pattern:

```java
// shuffle, then sort — kills quicksort worst-case input
static void sort(int[] a) {
    Random rnd = new Random();
    for (int i = a.length - 1; i > 0; i--) {
        int j = rnd.nextInt(i + 1);
        int t = a[i]; a[i] = a[j]; a[j] = t;
    }
    Arrays.sort(a);
}
```

To sort **pairs** without objects, pack them into one `long`:

```
packed = (long) key << 32 | (value & 0xFFFFFFFFL)
key    = (int) (packed >> 32)
value  = (int)  packed
```

**Read it as:** the sort key sits in the high 32 bits, so plain numeric
order on the `long` is the same as ordering by key then by value.

- The `& 0xFFFFFFFFL` mask stops a negative `value` from sign-extending
  into the key's bits.
- This only works for non-negative keys. For signed keys, add an offset
  first.

### 4.3 Trap 5 in detail — recursion depth

The JVM default stack is about 512 kB. A DFS over a path graph of
`2·10⁵` nodes blows it. Two fixes, both used in this folder:

```java
// Fix A — run the whole solution on a thread with a 1<<26 stack
public static void main(String[] args) {
    new Thread(null, Main::solve, "main", 1 << 26).start();
}
```

```java
// Fix B — iterative DFS with an explicit int[] stack (preferred)
int[] stack = new int[n + 1];
int top = 0;
stack[top++] = root;
while (top > 0) {
    int u = stack[--top];
    // ... process u, push children ...
}
```

Fix B is preferred in this folder: it is judge-independent and its cost
is visible. Fix A is the one-line rescue when a recursive formulation
is much clearer (tree DP, Tarjan SCC).

---

## 5. Constant-factor budget

The number to hold in your head on a 1-second limit:

```
C++   ~ 10⁸ – 10⁹ simple operations per second
Java  ~ 10⁸        simple operations per second (array-heavy)
Java  ~ 10⁷        when boxing / HashMap is in the loop
```

**Read it as:** with primitive arrays Java is within ~2× of C++ and the
same limit is winnable; with boxed collections in the inner loop you
lose an order of magnitude and no algorithmic cleverness saves you.

Use this to reject an approach before writing it:

| n | Budget allows |
|---|---|
| `10¹⁸` | `O(log n)` or `O(1)` |
| `10⁶` | `O(n)`, `O(n log n)` |
| `2·10⁵` | `O(n log n)`, `O(n √n)` |
| `5000` | `O(n²)` |
| `20` | `O(2ⁿ)`, `O(2ⁿ · n)` |

---

## 6. Modular arithmetic — the house rules

Most counting problems ask for the answer mod `10⁹ + 7`.

```java
static final int MOD = 1_000_000_007;

static long add(long a, long b) { return (a + b) % MOD; }
static long sub(long a, long b) { return (a - b + MOD) % MOD; }
static long mul(long a, long b) { return a * b % MOD; }

static long power(long b, long e, long m) {
    long r = 1; b %= m;
    while (e > 0) {
        if ((e & 1) == 1) r = r * b % m;
        b = b * b % m;
        e >>= 1;
    }
    return r;
}

// modular inverse, valid because MOD is prime (Fermat)
static long inv(long a) { return power(a, MOD - 2, MOD); }
```

**Read it as:** `power` is binary exponentiation — square the base,
consume one bit of the exponent per step, multiply into the result when
that bit is set. `O(log e)` multiplications.

- `sub` adds `MOD` before the modulo because Java's `%` keeps the sign
  of the dividend: `(-3) % 7` is `-3`, not `4`.
- `mul` is safe because two values `< 10⁹` multiply to `< 10¹⁸`, which
  fits in a signed `long` (`< 9.2·10¹⁸`).

---

## 7. How to read a problem file in this folder

Every file has the same eight sections, in the same order:

```
  1. Header      → id, link, difficulty, pattern, LC cousin
  2. The problem → restated statement + constraints + example
  3. What is really being asked → the insight, in plain English
  4. Brute force → the honest first idea, and why it dies
  5. Optimal approach → diagram, then the reasoning
  6. Java solution → complete, compilable, paste-ready
  7. Complexity → brute force vs optimal, side by side
  8. Gotchas + interview angle
```

Section 4 is not decoration. In an interview you state the brute force
first, name its complexity, then improve it — the file is written so
you can rehearse exactly that arc out loud.

---

## 8. Difficulty scale used in this folder

A five-star scale, calibrated against this repo's LeetCode notes:

| Stars | Means | LeetCode equivalent |
|---|---|---|
| ★☆☆☆☆ | Direct simulation or formula | Easy |
| ★★☆☆☆ | One standard technique | Easy / low Medium |
| ★★★☆☆ | Standard technique + a twist | Solid Medium |
| ★★★★☆ | Named algorithm you must know | Hard |
| ★★★★★ | Two ideas composed, or heavy math | Beyond LeetCode Hard |

Next: [01 — Introductory Problems](01-Introductory-Problems/README.md)
