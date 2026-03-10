package rs.ac.bg.etf.pp1;

import java.util.ArrayList;
import java.util.List;

import org.apache.log4j.Logger;

import rs.ac.bg.etf.pp1.ast.*;
import rs.etf.pp1.mj.runtime.Code;
import rs.etf.pp1.symboltable.Tab;
import rs.etf.pp1.symboltable.concepts.Obj;
import rs.etf.pp1.symboltable.concepts.Struct;

public class CodeGenerator extends VisitorAdaptor {

    private final Logger log = Logger.getLogger(getClass());

    private int mainPc = -1;
    private int enterPatchAdr = -1;

    // hidden temp locals per method
    private int tmp0Adr;
    private int tmp1Adr;
    private int tmp2Adr;

    public int getMainPC() {
        return mainPc;
    }

    // ================= helpers =================

    private boolean isCharLike(Struct s) {
        return s != null && (s == Tab.charType || s.getKind() == Struct.Char);
    }
    private void putLoadLocal(int adr) {
        Code.put(Code.load);
        Code.put(adr);
    }

    private void putStoreLocal(int adr) {
        Code.put(Code.store);
        Code.put(adr);
    }


    private void emitCall(Obj methodObj) {
        int offset = methodObj.getAdr() - Code.pc;
        Code.put(Code.call);
        Code.put2(offset);
    }

    private int getPrintWidth(MatchedPrint node) {
        if (node.getPrintWidthOpt() instanceof PrintWidthPresent) {
            return ((PrintWidthPresent) node.getPrintWidthOpt()).getN1();
        }
        return isCharLike(node.getExpr().struct) ? 1 : 5;
    }

    private List<DesignatorSuffix> collectSuffixes(DesignatorSuffixList list) {
        List<DesignatorSuffix> suffixes = new ArrayList<>();

        while (list instanceof DesignatorSuffixListMany) {
            DesignatorSuffixListMany many = (DesignatorSuffixListMany) list;
            suffixes.add(0, many.getDesignatorSuffix());
            list = many.getDesignatorSuffixList();
        }

        return suffixes;
    }

    private Obj baseObj(Designator d) {
        if (!(d instanceof DesignatorIdent)) return Tab.noObj;
        return Tab.find(((DesignatorIdent) d).getI1());
    }

    private List<DesignatorSuffix> suffixesOf(Designator d) {
        if (!(d instanceof DesignatorIdent)) return new ArrayList<>();
        return collectSuffixes(((DesignatorIdent) d).getDesignatorSuffixList());
    }

    private boolean isArrayElem(Designator d) {
        return d != null && d.obj != null && d.obj.getKind() == Obj.Elem;
    }

    private boolean isField(Designator d) {
        return d != null && d.obj != null && d.obj.getKind() == Obj.Fld;
    }

    private boolean isLength(Designator d) {
        List<DesignatorSuffix> suffixes = suffixesOf(d);
        return !suffixes.isEmpty()
                && suffixes.get(suffixes.size() - 1) instanceof DesignatorLength;
    }

    private boolean isEnumQualifiedConstant(Designator d) {
        if (!(d instanceof DesignatorIdent)) return false;

        Obj base = baseObj(d);
        if (base == null || base == Tab.noObj) return false;

        List<DesignatorSuffix> suffixes = suffixesOf(d);

        return !suffixes.isEmpty()
                && suffixes.get(suffixes.size() - 1) instanceof DesignatorField
                && base.getKind() == Obj.Type;
    }

    // ================= designator helpers =================

    private void prepareForRead(Designator d) {
        Obj base = baseObj(d);
        if (base == null || base == Tab.noObj) return;

        if (isArrayElem(d)) {
            putStoreLocal(tmp0Adr);
            Code.load(base);
            putLoadLocal(tmp0Adr);
            return;
        }

        if (isField(d)) {
            if (!isEnumQualifiedConstant(d)) {
                Code.load(base);
            }
            return;
        }

        if (isLength(d)) {
            Code.load(base);
        }
    }

    private void prepareForStore(Designator d) {
        Obj base = baseObj(d);
        if (base == null || base == Tab.noObj) return;

        if (isArrayElem(d)) {
            putStoreLocal(tmp1Adr);
            putStoreLocal(tmp0Adr);

            Code.load(base);
            putLoadLocal(tmp0Adr);
            putLoadLocal(tmp1Adr);
            return;
        }

        if (isField(d) && !isEnumQualifiedConstant(d)) {
            putStoreLocal(tmp1Adr);

            Code.load(base);
            putLoadLocal(tmp1Adr);
        }
    }

    private void prepareAddressOnly(Designator d) {
        Obj base = baseObj(d);
        if (base == null || base == Tab.noObj) return;

        if (isArrayElem(d)) {
            putStoreLocal(tmp0Adr);

            Code.load(base);
            putLoadLocal(tmp0Adr);
            return;
        }

        if (isField(d) && !isEnumQualifiedConstant(d)) {
            Code.load(base);
        }
    }

    private void emitIncDec(Designator d, boolean inc) {
        Obj obj = d.obj;
        if (obj == null || obj == Tab.noObj) return;

        if (obj.getKind() == Obj.Elem || obj.getKind() == Obj.Fld) {
            prepareAddressOnly(d);

            if (obj.getKind() == Obj.Elem)
                Code.put(Code.dup2);
            else
                Code.put(Code.dup);
        }

        Code.load(obj);
        Code.loadConst(1);

        Code.put(inc ? Code.add : Code.sub);

        Code.store(obj);
    }

    // ================= method handling =================

    @Override
    public void visit(MethodIdent methodIdent) {
        Code.put(Code.enter);

        enterPatchAdr = Code.pc;

        Code.put(0); // nFpars
        Code.put(0); // nLocals
    }

    @Override
    public void visit(MethodDeclaration methodDeclaration) {

        String methodName = methodDeclaration.getMethodIdent().getI1();
        Obj methodObj = Tab.find(methodName);

        int startPc = enterPatchAdr - 1;
        methodObj.setAdr(startPc);

        int nextAdr = 0;

        for (Obj local : methodObj.getLocalSymbols()) {
            if (local.getKind() == Obj.Var) {
                local.setAdr(nextAdr++);
            }
        }

        tmp0Adr = nextAdr++;
        tmp1Adr = nextAdr++;
        tmp2Adr = nextAdr++;

        Code.buf[enterPatchAdr] = (byte) methodObj.getLevel();
        Code.buf[enterPatchAdr + 1] = (byte) nextAdr;

        Code.put(Code.exit);
        Code.put(Code.return_);

        if ("main".equals(methodName)) {
            mainPc = startPc;
        }

        log.info("Generated method " + methodName);
    }

    // ================= factors =================

    @Override
    public void visit(FactorNum factorNum) {
        Code.loadConst(factorNum.getN1());
    }

    @Override
    public void visit(FactorChar factorChar) {
        Code.loadConst(factorChar.getC1());
    }

    @Override
    public void visit(FactorBool factorBool) {
        Code.loadConst(factorBool.getB1());
    }

    @Override
    public void visit(FactorNew factorNew) {

        if (factorNew.getNewArrayOpt() instanceof NewArrayPresent) {
            Code.put(Code.newarray);
            Code.put(isCharLike(factorNew.getType().struct) ? 0 : 1);
            return;
        }

        int fields =
                factorNew.struct != null
                        ? factorNew.struct.getNumberOfFields()
                        : 0;

        Code.put(Code.new_);
        Code.put2(fields * 4);
    }

    @Override
    public void visit(FactorDesignator factorDesignator) {

        Obj obj = factorDesignator.getDesignator().obj;

        if (obj == null || obj == Tab.noObj) return;

        if (factorDesignator.getFactorCallOpt() instanceof FactorCallPresent) {

            String name = obj.getName();

            if ("len".equals(name)) {
                Code.put(Code.arraylength);
            } else if (!"chr".equals(name) && !"ord".equals(name)) {
                emitCall(obj);
            }

            return;
        }

        if (isLength(factorDesignator.getDesignator())) {
            prepareForRead(factorDesignator.getDesignator());
            Code.put(Code.arraylength);
            return;
        }

        if (obj.getKind() == Obj.Elem || obj.getKind() == Obj.Fld) {
            prepareForRead(factorDesignator.getDesignator());
        }

        Code.load(obj);
    }

    // ================= arithmetic =================

    @Override
    public void visit(TermMulDivMod node) {

        Mulop op = node.getMulop();

        if (op instanceof MulopMul)
            Code.put(Code.mul);
        else if (op instanceof MulopDiv)
            Code.put(Code.div);
        else
            Code.put(Code.rem);
    }

    @Override
    public void visit(AddExprPlusMinus node) {

        Addop op = node.getAddop();

        Code.put(op instanceof AddopPlus ? Code.add : Code.sub);
    }

    @Override
    public void visit(AddExprUnaryMinus node) {
        Code.put(Code.neg);
    }

    // ================= conditions =================

    @Override
    public void visit(CondFactNode condFactNode) {
        // intentionally empty
    }

    // ================= ternary =================

    @Override
    public void visit(ExprTernary exprTernary) {

        putStoreLocal(tmp2Adr); // else
        putStoreLocal(tmp1Adr); // then
        putStoreLocal(tmp0Adr); // cond

        putLoadLocal(tmp2Adr);
        putLoadLocal(tmp0Adr);
        putLoadLocal(tmp1Adr);
        putLoadLocal(tmp2Adr);

        Code.put(Code.sub);
        Code.put(Code.mul);
        Code.put(Code.add);
    }

    // ================= designator statements =================

    @Override
    public void visit(DesignatorAssign node) {

        Obj target = node.getDesignator().obj;

        if (target == null || target == Tab.noObj) return;

        if (target.getKind() == Obj.Elem || target.getKind() == Obj.Fld) {
            prepareForStore(node.getDesignator());
        }

        Code.store(target);
    }

    @Override
    public void visit(DesignatorInc node) {
        emitIncDec(node.getDesignator(), true);
    }

    @Override
    public void visit(DesignatorDec node) {
        emitIncDec(node.getDesignator(), false);
    }

    @Override
    public void visit(DesignatorCall node) {

        Obj methodObj = node.getDesignator().obj;

        if (methodObj == null || methodObj == Tab.noObj) return;

        String name = methodObj.getName();

        if ("len".equals(name)) {
            Code.put(Code.arraylength);
            Code.put(Code.pop);
            return;
        }

        if (!"chr".equals(name) && !"ord".equals(name)) {

            emitCall(methodObj);

            if (methodObj.getType() != Tab.noType)
                Code.put(Code.pop);
        }
    }

    // ================= IO =================

    @Override
    public void visit(MatchedRead node) {

        Obj dst = node.getDesignator().obj;

        if (dst == null || dst == Tab.noObj) return;

        if (dst.getKind() == Obj.Elem || dst.getKind() == Obj.Fld) {
            prepareAddressOnly(node.getDesignator());
        }

        if (isCharLike(dst.getType()))
            Code.put(Code.bread);
        else
            Code.put(Code.read);

        Code.store(dst);
    }

    @Override
    public void visit(MatchedPrint node) {

        int width = getPrintWidth(node);

        Code.loadConst(width);

        Code.put(isCharLike(node.getExpr().struct)
                ? Code.bprint
                : Code.print);
    }

    // ================= return =================

    @Override
    public void visit(MatchedReturn node) {

        Code.put(Code.exit);
        Code.put(Code.return_);
    }
    
    private int relopCode(Relop relop) {
        if (relop instanceof RelopEq) return Code.eq;
        if (relop instanceof RelopNonEq) return Code.ne;
        if (relop instanceof RelopGreater) return Code.gt;
        if (relop instanceof RelopGreaterEq) return Code.ge;
        if (relop instanceof RelopLess) return Code.lt;
        return Code.le;
    }

    private void materializeBoolFromValue() {
        Code.loadConst(0);
        Code.putFalseJump(Code.ne, 0);
        int falseAdr = Code.pc - 2;

        Code.loadConst(1);
        Code.putJump(0);
        int endAdr = Code.pc - 2;

        Code.fixup(falseAdr);
        Code.loadConst(0);
        Code.fixup(endAdr);
    }
    
    private CondFact extractSingleCondFact(Condition cond) {

        if (!(cond instanceof ConditionNode))
            return null;

        CondTerm condTerm = ((ConditionNode) cond).getCondTerm();

        if (!(condTerm instanceof CondTermNode))
            return null;

        return ((CondTermNode) condTerm).getCondFact();
    }
    
    @Override
    public void visit(ExprCond exprCond) {

        CondFact fact = extractSingleCondFact(exprCond.getCondition());

        if (!(fact instanceof CondFactNode))
            return;

        if (((CondFactNode) fact).getCondFactRelopOpt() instanceof CondFactWithRelop) {

            Relop relop =
                ((CondFactWithRelop)
                ((CondFactNode) fact).getCondFactRelopOpt()).getRelop();

            Code.putFalseJump(relopCode(relop), 0);
            int falseAdr = Code.pc - 2;

            Code.loadConst(1);
            Code.putJump(0);
            int endAdr = Code.pc - 2;

            Code.fixup(falseAdr);
            Code.loadConst(0);
            Code.fixup(endAdr);

        } else {
            materializeBoolFromValue();
        }
    }
}