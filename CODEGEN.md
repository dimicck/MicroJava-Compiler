# MikroJava Code Generator Implementation Guide

## Purpose

This document is a practical implementation guide for building a **code generator** for a MikroJava compiler. It is written for an engineer who already has, or is concurrently building, lexical analysis, parsing, semantic analysis, and a symbol table.

The goal of the code generator is to translate a semantically validated MikroJava AST / parser reduction stream into **MikroJava VM bytecode**.

The guide consolidates the VM model and the generation patterns shown in the course material, and turns them into an engineering plan.

---

## 1. Mental model: what the code generator is targeting

MikroJava targets a **stack-based virtual machine**.

The VM has these relevant memory areas:

- **Code**: byte array containing emitted bytecode.
- **StaticData**: global/static variables, one 32-bit word each.
- **Heap**: dynamically allocated objects and arrays.
- **ProcStack**: activation records for methods, including locals.
- **ExprStack**: operand stack used by instructions and for passing method arguments / return values.

Key consequences for the generator:

1. **Expression evaluation is stack-oriented.**
   You do not generate register code. You generate code that leaves intermediate values on the expression stack.
2. **Addresses are already resolved.**
   The VM uses fixed offsets/addresses rather than symbolic lookup at runtime.
3. **Types are mostly a compile-time concern.**
   The bytecode does not encode operand types the way JVM bytecode does, so semantic correctness must be enforced before or during generation.
4. **Method calls, field access, array access, and control flow all reduce to a few bytecode patterns.**

---

## 2. Generator architecture

### 2.1 Core `Code` module

Implement a `Code` utility/class that owns:

- `byte[] buf` — code buffer
- `int pc` — next free byte in the buffer
- opcode constants
- helpers for emitting 1-, 2-, and 4-byte operands
- helpers for common generation patterns such as `load`, `store`, jumps, and fixups

Minimal structure:

```java
class Code {
    private static byte[] buf = new byte[8192];
    public static int pc = 0;
    public static int mainPc = 0;

    public static void put(int x) {
        buf[pc++] = (byte) x;
    }

    public static void put2(int x) {
        put(x >> 8);
        put(x);
    }

    public static void put4(int x) {
        put2(x >> 16);
        put2(x);
    }
}
```

The teaching material explicitly uses a byte buffer and a program counter because forward jumps require later patching.

### 2.2 Division of responsibility

A clean split is:

- **Parser / AST visitor** decides *when* generation happens.
- **Semantic layer / symbol table** decides *what object* a designator refers to and what its type is.
- **Code module** decides *which exact bytecode sequence* to emit for that object or construct.

This is the right separation because most generation decisions are driven by symbol-table facts such as:

- constant vs local variable vs global variable
- field vs array element
- local variable address
- field offset
- method address
- number of formal parameters
- total number of locals

---

## 3. The central abstraction: operand kind

The most important engineering idea in the material is that **the same syntactic designator can denote different runtime storage kinds**, and that determines the emitted opcode.

For code generation, designators should already be represented by symbol-table entries similar to `Obj` records with kinds such as:

- constant
- variable
- field
- array element
- method

The generator must distinguish at least these effective operand categories:

- **constant** → emit `const_*` / `const`
- **local variable** → emit `load` / `load_n`
- **global variable** → emit `getstatic`
- **field** → emit `getfield`
- **array element** → emit `aload` or `baload`
- **already on expression stack** → emit nothing

This is the basis of `Code.load(...)` and `Code.store(...)`.

---

## 4. Implement `load(obj)` first

If one helper must be correct before anything else works, it is `load(obj)`.

Its job is:

> Given a symbol-table entry describing a value-bearing operand, emit bytecode that leaves that value on the expression stack.

A practical implementation skeleton:

```java
public static void load(Obj object) {
    switch (object.kind) {
        case Obj.Con:
            loadConst(object.adr);
            break;

        case Obj.Var:
            if (object.level == 0) {
                put(getstatic);
                put2(object.adr);
            } else if (0 <= object.adr && object.adr <= 3) {
                put(load0 + object.adr);
            } else {
                put(load);
                put(object.adr);
            }
            break;

        case Obj.Fld:
            put(getfield);
            put2(object.adr);
            break;

        case Obj.Elem:
            if (object.type.kind == Struct.Char) {
                put(baload);
            } else {
                put(aload);
            }
            break;

        default:
            throw new IllegalStateException("Illegal operand for load");
    }
}
```

### 4.1 Why this works

- **Constant**: push literal value.
- **Local variable**: local slot index is already known.
- **Global variable**: use static data index.
- **Field**: object address must already be on the expression stack; `getfield offset` consumes it and pushes the field value.
- **Array element**: array base address and index must already be on the expression stack; `aload` / `baload` consumes them and pushes the element value.

### 4.2 The precondition matters

`load(obj)` for `Fld` and `Elem` only works if the code that built the designator has already left the required receiver/base data on the expression stack.

That is not optional. It is the core convention that makes complex designators work.

---

## 5. Implement `store(obj)` second

`store(obj)` is the mirror image of `load(obj)`.

Its job is:

> Given a symbol-table entry describing a writable designator, emit bytecode that stores the value currently on the expression stack into that designator.

Skeleton:

```java
public static void store(Obj object) {
    switch (object.kind) {
        case Obj.Var:
            if (object.level == 0) {
                put(putstatic);
                put2(object.adr);
            } else if (0 <= object.adr && object.adr <= 3) {
                put(store0 + object.adr);
            } else {
                put(store);
                put(object.adr);
            }
            break;

        case Obj.Fld:
            put(putfield);
            put2(object.adr);
            break;

        case Obj.Elem:
            if (object.type.kind == Struct.Char) {
                put(bastore);
            } else {
                put(astore);
            }
            break;

        default:
            throw new IllegalStateException("Illegal operand for store");
    }
}
```

### 5.1 Required stack shapes before `store`

Before calling `store(obj)`, the stack must be arranged as follows:

- local/global variable assignment: `..., value`
- field assignment: `..., objectAddress, value`
- array element assignment: `..., arrayAddress, index, value`

If these shapes are wrong, the bytecode is wrong.

That is the real invariant your parser actions / AST visitor must preserve.

---

## 6. Designator generation strategy

Do **not** blindly generate code as soon as you parse an identifier.

A designator may appear in two fundamentally different contexts:

- **r-value context**: its value is needed
- **l-value context**: it is the destination of an assignment or increment/decrement

Because of that, the material places `load(...)` not in the raw `designator` production, but at the first expression-only level such as `factor`.

That is the correct design.

### 6.1 Rule

- Parsing / visiting a designator should primarily compute and return its symbol-table object and prepare any necessary base addresses for composite access.
- Only the enclosing context decides whether to call `load(obj)` or `store(obj)`.

### 6.2 Consequence

The code generator should treat a designator as a **deferred access description**, not immediately as a value.

---

## 7. Simple expressions

For arithmetic expressions, the generator should rely on this invariant:

> Every subexpression leaves its value on the expression stack.

Then a binary arithmetic node only needs to emit the operation itself.

Example for `a + b`:

1. generate code for left operand → pushes left value
2. generate code for right operand → pushes right value
3. emit `add`

This generalizes directly:

- `+` → `add`
- `-` → `sub`
- `*` → `mul`
- `/` → `div`
- `%` → `rem`
- unary `-` → `neg`

### 7.1 Important operand-order warning

Subtraction and division are order-sensitive.

If the VM spec defines:

- `sub`: pop right operand, then left operand, compute `left - right`
- `div`: pop right operand, then left operand, compute `left / right`

then left subtree must be generated **before** right subtree.

That sounds obvious, but it is the first place broken generators leak wrong semantics.

---

## 8. Field access generation

For a designator like:

```text
obj.field
```

there are two separate tasks:

1. semantically verify that `obj` is a class/reference type and `field` exists in that class
2. generate code so the VM can access the field

### 8.1 Runtime requirement

`getfield offset` and `putfield offset` operate on an object address already present on the expression stack.

### 8.2 Generation rule

When resolving `obj.field`:

- first generate / load the receiver `obj`, leaving its address on the expression stack
- then resolve `field` to a field symbol containing the correct field offset
- return that field symbol as the effective result designator

That way:

- in r-value context, later `load(fieldObj)` emits `getfield offset`
- in l-value context, later `store(fieldObj)` emits `putfield offset`

### 8.3 Why chained field access works

For:

```text
x.y.z
```

this convention composes naturally:

- generate `x`, push object address
- `load(yField)` emits `getfield yOffset`, yielding the address/value of `x.y`
- then the next field access continues from there

If `y` is itself an object reference, the chain remains valid.

---

## 9. Array element access generation

For:

```text
a[i]
```

semantic preconditions are:

- `a` must be an array
- `i` must be `int`

### 9.1 Runtime requirement

`aload` / `astore` / `baload` / `bastore` require:

- array base address on stack
- index on stack

### 9.2 Generation rule

When resolving `a[i]`:

1. generate / load `a`, leaving array base address on the expression stack
2. generate `i`, leaving index on the expression stack
3. return a synthetic symbol-table object of kind `Elem` whose type is the array element type

Then:

- r-value context → `load(elemObj)` emits `aload` or `baload`
- l-value context → `store(elemObj)` emits `astore` or `bastore`

### 9.3 Char-array special case

This is easy to get wrong.

- ordinary arrays are word-based and use `aload` / `astore`
- `char[]` is byte-based and uses `baload` / `bastore`

Do not infer this from syntax. Infer it from the element type.

---

## 10. Assignment generation

The assignment statement is the place where the deferred designator model pays off.

General form:

```text
Designator = Expr;
```

Generation algorithm:

1. generate the designator preparation code needed for the left side
   - for field assignment, this leaves object address on stack
   - for array assignment, this leaves array base address and index on stack
   - for simple local/global variable, nothing extra is needed
2. generate the right-hand expression, leaving its value on stack
3. emit `store(designatorObj)`

### 10.1 Resulting stack shapes

- `localVar = expr;`
  - after expression: `..., value`
  - emit `store[_n]`

- `globalVar = expr;`
  - after expression: `..., value`
  - emit `putstatic`

- `obj.f = expr;`
  - after left-side preparation: `..., objAddr`
  - after expression: `..., objAddr, value`
  - emit `putfield fieldOffset`

- `a[i] = expr;`
  - after left-side preparation: `..., arrayAddr, index`
  - after expression: `..., arrayAddr, index, value`
  - emit `astore` or `bastore`

That exact sequencing is one of the main correctness checkpoints for the entire generator.

---

## 11. Method call generation

For a call expression:

```text
m(a, b)
```

or statement call:

```text
m(a, b);
```

### 11.1 Calling convention

Arguments are pushed onto the expression stack by evaluating the actual parameters in order.

Then `call offset` transfers control to the callee.

The callee’s `enter` instruction consumes those arguments from the expression stack into local slots for formal parameters.

### 11.2 Generation algorithm

1. semantically verify the target is a method
2. generate each actual argument expression in source order
3. emit `call relOffset`
4. for expression context, the return value remains on the expression stack
5. for statement context, if a non-void return value is produced and unused, discard it if required by your language semantics / runtime conventions

### 11.3 Relative address computation

The material uses a relative target:

```java
int dest = methodObj.adr - Code.pc;
Code.put(Code.call);
Code.put2(dest);
```

Use the exact VM convention from your instruction encoding. If the spec defines jump offsets relative to the beginning of the current instruction or to `pc + 1`, keep that convention consistent everywhere.

Do not improvise here. A one-byte mistake breaks all calls and jumps.

---

## 12. Method prologue / epilogue generation

When beginning a method declaration, emit its entry sequence immediately after opening its local scope and after formal parameters have been inserted into that scope.

### 12.1 At method start

You need:

- method start address (`o.adr = Code.pc`)
- number of formal parameters (`o.level = paramCount` in the course material)
- total number of local variables in the current method scope

Emit:

```java
Code.put(Code.enter);
Code.put(paramCount);
Code.put(totalLocalCount);
```

### 12.2 `main`

If the method is `main`, record:

```java
Code.mainPc = Code.pc;
```

Also enforce that `main` is `void` if that is part of your MicroJava variant.

### 12.3 Method end

Two cases:

- **void method**: emit implicit epilogue if control reaches the end

```java
Code.put(Code.exit);
Code.put(Code.return_);
```

- **non-void method**: reaching the end without explicit `return expr;` is an error. The material suggests emitting a `trap` afterward so runtime fails if control still escapes past all explicit returns.

That is sensible and worth keeping.

---

## 13. Return statement generation

For:

```text
return expr;
```

Generation logic:

1. semantically verify method is non-void
2. semantically verify expression type is assignment-compatible with declared return type
3. generate the expression, leaving return value on the expression stack
4. emit:

```java
Code.put(Code.exit);
Code.put(Code.return_);
```

For a plain `return;` in a void method, emit the same `exit` and `return_` without first generating an expression.

### 13.1 Important semantic flag

Track whether an explicit return was seen in the current non-void method.

You need that flag to diagnose missing returns at method end.

---

## 14. Control flow: unconditional and conditional jumps

### 14.1 Basic instructions

You need support for:

- `jmp offset`
- `jeq`, `jne`, `jlt`, `jle`, `jgt`, `jge`

A standard helper set is:

```java
static final int eq = 0, ne = 1, lt = 2, le = 3, gt = 4, ge = 5;
static final int[] inverse = { ne, eq, ge, gt, le, lt };

public static void putJump(int targetPc) {
    put(jmp);
    put2(targetPc - pc + 1);
}

public static void putFalseJump(int relOp, int targetPc) {
    put(jeq + inverse[relOp]);
    put2(targetPc - pc + 1);
}

public static void fixup(int patchAddress) {
    put2At(patchAddress, pc - patchAddress + 1);
}
```

You will need a helper like `put2At(address, value)` for patching already-emitted bytes.

### 14.2 Why `putFalseJump` uses inverse relation

If the source condition is:

```text
if (a > b)
```

then the generated branch for skipping the `then` block is logically:

```text
if (!(a > b)) jump else_or_end
```

That is why `gt` becomes `jle`.

This inversion is not cosmetic. It is the right low-level shape for structured code generation.

---

## 15. Backpatching

Backward jumps are easy because the target address is already known.

Forward jumps are not.

For forward jumps:

1. emit jump opcode
2. emit placeholder offset, typically `0`
3. remember the address of the offset field
4. once the target becomes known, patch the offset

This pattern is used everywhere in structured control flow.

Do not scatter ad-hoc patch logic through the parser. Centralize it in the `Code` helper layer.

---

## 16. `while` generation

Canonical form:

```text
top:
    code(condition)
    falseJump end
    code(body)
    jump top
end:
```

Generation algorithm:

1. record `top = Code.pc`
2. generate condition so that its comparison operands are on the stack and the relational operator is known
3. emit `putFalseJump(op, 0)`
4. remember patch address for that jump
5. generate loop body
6. emit `putJump(top)`
7. patch false-jump target to current `pc`

This is the exact structure you want. It handles nested loops naturally.

---

## 17. `if` / `if-else` generation

### 17.1 `if (cond) stmt`

Canonical form:

```text
code(condition)
falseJump end
code(thenStmt)
end:
```

### 17.2 `if (cond) stmt1 else stmt2`

Canonical form:

```text
code(condition)
falseJump elseLabel
code(stmt1)
jump end
elseLabel:
code(stmt2)
end:
```

Generation algorithm:

1. generate condition
2. emit false jump with placeholder to else / end
3. generate then-branch
4. if there is an else-branch:
   - emit unconditional jump with placeholder to end
   - patch first placeholder to current `pc` (start of else)
   - generate else-branch
   - patch second placeholder to current `pc` (end)
5. otherwise patch the false jump directly to current `pc`

Again, this nests correctly as long as patch addresses are stored per syntactic occurrence.

---

## 18. Condition generation

Your parser or AST needs to supply enough information to choose the relational jump.

A condition such as:

```text
a > b
```

should generate:

1. code for `a`
2. code for `b`
3. later, a branch instruction chosen from the relational operator

Keep the operator as an internal enum/int until the enclosing control-flow construct decides whether it needs a direct jump or an inverted false jump.

That is cleaner than emitting comparison code too early.

---

## 19. Constants and small instruction optimizations

The VM has compact opcodes for some common operations:

- `load0` ... `load3`
- `store0` ... `store3`
- specialized constant loads such as `const_0` ... `const_5`, `const_m1`

The teaching material uses those forms in `load(...)` for local slots `0..3`.

You should do the same. It improves code density and is trivial to implement.

Similarly, implement a `loadConst(int value)` helper that selects the shortest legal form.

---

## 20. Local variables and formal parameters

Formal parameters are typically inserted into the method scope as local variables.

The VM `enter paramCount, localCount` instruction expects:

- `paramCount` = number of formal parameters
- `localCount` = total number of local slots in the activation record

The first `paramCount` local slots correspond to the formal parameters.

That means your symbol table must assign local addresses consistently:

- parameters first
- then method-local variables

If your symbol-table layer already does this, the generator should rely on it instead of recomputing layout.

---

## 21. Objects, arrays, and allocation

The VM model matters here.

### 21.1 Objects

`new s` allocates `s` bytes and pushes the object address.

The generator must know the total object size in bytes, derived from the number of fields.

A practical formula is:

```text
objectSizeInBytes = fieldCount * 4
```

assuming one word per field.

### 21.2 Arrays

`newarray b` expects the array length on the expression stack.

The operand `b` chooses element width:

- byte array for `char[]`
- word array for other element types

The VM stores the array length in a hidden first word.

That matters only conceptually for generation; `arraylength` handles retrieval.

### 21.3 Default initialization

Global memory, locals, heap objects, and arrays are zero/null initialized by the VM model.

Do not generate explicit initialization code unless your source semantics require it.

---

## 22. Composite statements that are easy to break

### 22.1 Assignment to array element inside an expression-heavy context

Example:

```text
a[f(x)] = g(y) + 1;
```

Correct sequence must preserve stack order:

1. evaluate `a` → push array address
2. evaluate `f(x)` → push index
3. evaluate `g(y) + 1` → push value
4. emit `astore` / `bastore`

If you evaluate the right-hand side before the index, the stack shape is wrong.

### 22.2 Field assignment through nested designators

Example:

```text
x.y.z = t;
```

Left side preparation must leave the address of `x.y` on the stack, not the value of `x.y.z`.

That is why designator resolution and value loading must stay distinct.

### 22.3 Function call used inside another expression

Example:

```text
a + m(b, c) * d
```

The call must leave its return value on the stack exactly like any other factor.

Do not special-case this after the call. The standard expression machinery should consume it naturally.

---

## 23. Object file emission

The VM specification describes a simple object-file format containing at least:

- magic header (`MJ`)
- code size
- static data size
- `mainPC`
- code bytes

Your final emission step should therefore:

1. finish bytecode generation into `buf`
2. know the final `pc` as code size
3. know total global/static word count
4. know `mainPc`
5. serialize header + code in the expected byte order

Keep this as a final pass. Do not mix file serialization with ordinary statement generation.

---

## 24. Recommended implementation order

A sane build sequence is:

1. implement opcode constants and raw emit helpers
2. implement `loadConst`
3. implement `load(obj)`
4. implement `store(obj)`
5. implement expression generation for constants, variables, unary minus, binary arithmetic
6. implement assignments
7. implement jump helpers and patching
8. implement `if`, `if-else`, `while`
9. implement method declarations, prologue, epilogue, returns
10. implement method calls
11. implement field access
12. implement array access
13. implement object / array allocation
14. implement object-file writing

That order minimizes the number of moving parts at each step.

---

## 25. Test plan

Do not test this with one large program. That hides faults.

Use a staged suite.

### 25.1 Expression tests

- constant expression
- local/global variable expression
- precedence and associativity
- unary minus
- division/subtraction operand order

### 25.2 Assignment tests

- local assignment
- global assignment
- field assignment
- array assignment
- char-array assignment

### 25.3 Control-flow tests

- `if`
- `if-else`
- nested `if-else`
- `while`
- nested `while`
- mixed `if` inside `while`

### 25.4 Method tests

- void method with explicit return
- void method with implicit fallthrough
- non-void method with valid return
- non-void method missing return
- method call in statement context
- method call in expression context
- multiple arguments

### 25.5 Heap / object / array tests

- `new` object and field access
- `newarray` int
- `newarray` char
- `arraylength`
- nested field and array access

### 25.6 Diagnostics

Make sure semantic errors are caught before generation wherever possible:

- assignment to non-lvalue
- field access on non-class type
- array indexing on non-array type
- non-int index
- calling non-method symbol
- wrong argument count / types
- missing return in non-void method

---

## 26. Practical engineering rules

1. **Treat stack shape as an invariant.**
   At every generator entry point, know exactly what must be on the expression stack before and after emission.
2. **Do not generate value loads too early.**
   Keep designator resolution and value loading separate.
3. **Centralize opcode selection.**
   Do not duplicate local/global/field/element logic in parser actions.
4. **Patch jumps only through helpers.**
   Raw manual offset rewriting scattered through the parser is where maintenance goes to die.
5. **Keep semantic checks in the semantic layer, not in the byte emitter.**
   The emitter should assume it is handed legal objects and legal types.
6. **Use tiny programs to verify each opcode pattern.**
   Bytecode generators fail locally; test locally.

---

## 27. Minimal reference skeleton

The following is not complete production code, but it captures the intended structure.

```java
final class Code {
    static byte[] buf = new byte[8192];
    static int pc = 0;
    static int mainPc = 0;

    static final int load = 1, load0 = 2, load1 = 3, load2 = 4, load3 = 5;
    static final int store = 6, store0 = 7, store1 = 8, store2 = 9, store3 = 10;
    static final int getstatic = 11, putstatic = 12;
    static final int getfield = 13, putfield = 14;
    static final int const0 = 15, const1 = 16, const2 = 17, const3 = 18, const4 = 19, const5 = 20, constm1 = 21, const_ = 22;
    static final int add = 23, sub = 24, mul = 25, div = 26, rem = 27, neg = 28;
    static final int new_ = 32, newarray = 33;
    static final int aload = 34, astore = 35, baload = 36, bastore = 37, arraylength = 38;
    static final int pop = 39, dup = 40;
    static final int jmp = 42, jeq = 43, jne = 44, jlt = 45, jle = 46, jgt = 47, jge = 48;
    static final int call = 49, return_ = 50, enter = 51, exit = 52, trap = 54;

    static final int eq = 0, ne = 1, lt = 2, le = 3, gt = 4, ge = 5;
    static final int[] inverse = { ne, eq, ge, gt, le, lt };

    static void put(int x) { buf[pc++] = (byte)x; }
    static void put2(int x) { put(x >> 8); put(x); }
    static void put4(int x) { put2(x >> 16); put2(x); }

    static void put2At(int adr, int x) {
        buf[adr] = (byte)(x >> 8);
        buf[adr + 1] = (byte)x;
    }

    static void loadConst(int value) {
        switch (value) {
            case -1: put(constm1); break;
            case 0: put(const0); break;
            case 1: put(const1); break;
            case 2: put(const2); break;
            case 3: put(const3); break;
            case 4: put(const4); break;
            case 5: put(const5); break;
            default:
                put(const_);
                put4(value);
                break;
        }
    }

    static void load(Obj object) { /* as described above */ }
    static void store(Obj object) { /* as described above */ }

    static void putJump(int targetPc) {
        put(jmp);
        put2(targetPc - pc + 1);
    }

    static void putFalseJump(int relop, int targetPc) {
        put(jeq + inverse[relop]);
        put2(targetPc - pc + 1);
    }

    static void fixup(int patchAdr) {
        put2At(patchAdr, pc - patchAdr + 1);
    }
}
```

---

## 28. Final checklist

Before you call the generator done, verify all of the following:

- `load(obj)` distinguishes constant / local / global / field / array element correctly
- `store(obj)` mirrors it correctly
- designators do not eagerly load values in l-value contexts
- char arrays use `baload` / `bastore`
- method arguments are generated in source order
- method prologues emit `enter paramCount, localCount`
- `mainPc` is captured correctly
- `return` emits `exit` + `return_`
- all forward jumps are backpatched correctly
- relative offsets use one consistent convention everywhere
- object and array allocation use correct size/element-width rules
- object file header is serialized correctly

If any one of these is wrong, the generator is not mostly correct. It is broken.

---

## Source basis

This guide is based on the provided course material for MikroJava code generation and the MikroJava VM specification, especially the sections covering bytecode buffer emission, operand loading/storing, designator handling, assignment, jumps/backpatching, `if`/`while`, method calls, method declarations, return handling, VM memory organization, and instruction semantics.
mikrojava_code_generator_guide.md
Displaying mikrojava_code_generator_guide.md.