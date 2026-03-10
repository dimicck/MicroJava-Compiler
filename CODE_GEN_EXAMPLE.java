package rs.ac.bg.etf.pp1;

import java.util.ArrayList;
import java.util.List;
import java.util.Stack;

import org.apache.log4j.Logger;

import rs.ac.bg.etf.pp1.ast.*;
import rs.etf.pp1.mj.runtime.Code;
import rs.etf.pp1.symboltable.Tab;
import rs.etf.pp1.symboltable.concepts.Obj;
import rs.etf.pp1.symboltable.concepts.Struct;

public class CodeGenerator extends VisitorAdaptor {

	Logger log = Logger.getLogger(getClass());
	
	private int mainPC = 0;
	
	public int getMainPC() {
		return this.mainPC;
	}
	
	@Override
	public void visit(MethodName methodName) {
		methodName.obj.setAdr(Code.pc);
		if (methodName.getI1().equalsIgnoreCase("main"))
			this.mainPC = Code.pc;
		
		Code.put(Code.enter);
		Code.put(methodName.obj.getLevel());
		Code.put(methodName.obj.getLocalSymbols().size());
	}
	
	@Override
	public void visit(MethodDecl methodDecl) {
		if (methodDecl.getReturnType() instanceof ReturnTypeNoVoid) {
			Code.put(Code.trap);
			Code.put(1);
			return;
		}
		
		Code.put(Code.exit);
		Code.put(Code.return_);
	}
	
	@Override
	public void visit(StatementPrint statementPrint) {
		if (statementPrint.getNumConsts() instanceof NumConstsExist) {
			NumConstsExist temp = (NumConstsExist)statementPrint.getNumConsts();
			Code.loadConst(temp.getN1());
		}
		else
			Code.loadConst(0);
		
		if (statementPrint.getExpr().struct.equals(Tab.charType))
			Code.put(Code.bprint);
		else
			Code.put(Code.print);
	}
	
	@Override
	public void visit(FactorNumber factorNumber) {
		Code.loadConst(factorNumber.getN1());
	}
	
	@Override
	public void visit(FactorCharacter factorCharacter) {
		Code.loadConst(factorCharacter.getC1());
	}
	
	@Override
	public void visit(FactorBool factorBool) {
		Code.loadConst(factorBool.getB1());
	}
	
	@Override
	public void visit(FactorDesignator factorDesignator) {
		Designator designator = factorDesignator.getDesignator();
		
		if (!(designator instanceof DesignatorOther))
			Code.load(designator.obj);
		else {
			DesignatorOther designatorOther = (DesignatorOther)designator;
			if (designatorOther.getDesignatorMore() instanceof DesignatorLength) {
				Obj arrObj = designatorOther.getName().obj;
				Code.put(Code.arraylength);
			}
			else if (designatorOther.getDesignatorMore() instanceof DesignatorEnum) {
				Code.load(designator.obj);
			}
			else if (designatorOther.getDesignatorMore() instanceof DesignatorArray) {
				Code.load(designator.obj);
			}
		}
	}
	
	@Override
	public void visit(FactorNew factorNew) {
		Code.put(Code.newarray);
		if (factorNew.getType().struct.equals(Tab.charType))
			Code.put(0);
		else
			Code.put(1);
	}
	
	@Override
	public void visit(FactorMeth factorMeth) {
		if (factorMeth.getDesignator().obj.getName().equals("chr") ||
				factorMeth.getDesignator().obj.getName().equals("ord"))
			return;
		
		if (factorMeth.getDesignator().obj.getName().equals("len")) {
			Code.put(Code.arraylength);
			return;
		}
		
		int offset = factorMeth.getDesignator().obj.getAdr() - Code.pc;
		Code.put(Code.call);
		Code.put2(offset);
	}
	
	@Override
	public void visit(Name name) {
		if (name.obj.getType().getKind() != Struct.Enum)
			Code.load(name.obj);
	}
	
	@Override
	public void visit(TermListAdd termListAdd) {
		if (termListAdd.getAddop() instanceof AddopPlus)
			Code.put(Code.add);
		else if (termListAdd.getAddop() instanceof AddopMinus)
			Code.put(Code.sub);
	}
	
	@Override
	public void visit(FactorListMul factorListMul) {
		if (factorListMul.getMulop() instanceof MulopMul)
			Code.put(Code.mul);
		else if (factorListMul.getMulop() instanceof MulopDiv)
			Code.put(Code.div);
		else if (factorListMul.getMulop() instanceof MulopPerctentage)
			Code.put(Code.rem);
	}
	
	@Override
	public void visit(DesignatorStatementAssign designatorStatementAssign) {
		Code.store(designatorStatementAssign.getDesignator().obj);
	}
	
	@Override
	public void visit(DesignatorStatementInc designatorStatementInc) {
		if (designatorStatementInc.getDesignator().obj.getKind() == Obj.Elem)
			Code.put(Code.dup2);
		
		Code.load(designatorStatementInc.getDesignator().obj);
		Code.loadConst(1);
		Code.put(Code.add);
		Code.store(designatorStatementInc.getDesignator().obj);
	}
	
	@Override
	public void visit(DesignatorStatementDec designatorStatementDec) {
		if (designatorStatementDec.getDesignator().obj.getKind() == Obj.Elem)
			Code.put(Code.dup2);
		
		Code.load(designatorStatementDec.getDesignator().obj);
		Code.loadConst(1);
		Code.put(Code.sub);
		Code.store(designatorStatementDec.getDesignator().obj);
	}
	
	@Override
	public void visit(DesignatorStatementFun designatorStatementFun) {
		if (designatorStatementFun.getDesignator().obj.getName().equals("chr") ||
				designatorStatementFun.getDesignator().obj.getName().equals("ord") ||
				designatorStatementFun.getDesignator().obj.getName().equals("len")) {
			Code.put(Code.pop);
			return;
		}
		
		int offset = designatorStatementFun.getDesignator().obj.getAdr() - Code.pc;
		Code.put(Code.call);
		Code.put2(offset);
			
		if (designatorStatementFun.getDesignator().obj.getType() != Tab.noType)
			Code.put(Code.pop);
	}
	
	@Override
	public void visit(StatementReturn statementReturn) {
		Code.put(Code.exit);
		Code.put(Code.return_);
	}
	
	@Override
	public void visit(StatementReturnWithExpr statementReturn) {
		
		Code.put(Code.exit);
		Code.put(Code.return_);
	}
	
	@Override
	public void visit(StatementRead statementRead) {
		if (statementRead.getDesignator().obj.getType().equals(Tab.charType))
			Code.put(Code.bread);
		else
			Code.put(Code.read);
		
		Code.store(statementRead.getDesignator().obj);
	}
	
	@Override
	public void visit(TermListMinus termListMinus) {
		Code.put(Code.neg);
	}
	
	
	
	private int getRelop(Relop relop) {
		if (relop instanceof RelopEqual)
			return Code.eq;
		else if (relop instanceof RelopNotEqual)
			return Code.ne;
		else if (relop instanceof RelopGreater)
			return Code.gt;
		else if (relop instanceof RelopGreaterEqual)
			return Code.ge;
		else if (relop instanceof RelopLesser)
			return Code.lt;
		else
			return Code.le;
	}
	
	private Stack<List<Integer>> andAddr = new Stack<>();
	private Stack<List<Integer>> orAddr = new Stack<>();
	
	@Override
	public void visit(CondFactSimple condFact) {
		Code.loadConst(0);
		Code.putFalseJump(Code.ne, 0);
		int labelFalse = Code.pc - 2;
		
		Code.loadConst(1);
		Code.putJump(0);
		int labelTrue = Code.pc - 2;
		
		Code.fixup(labelFalse);
		Code.loadConst(0);
		
		Code.fixup(labelTrue);
	}
	
	@Override
	public void visit(CondFactRelop condFact) {
		Code.putFalseJump(getRelop(condFact.getRelop()), 0);
		int labelFalse = Code.pc - 2;
		
		Code.loadConst(1);
		Code.putJump(0);
		int labelTrue = Code.pc - 2;
		
		Code.fixup(labelFalse);
		Code.loadConst(0);
		
		Code.fixup(labelTrue);
	}
	
	@Override
	public void visit(AndBegin andBegin) {
		andAddr.push(new ArrayList<>());
	}
	
	@Override
	public void visit(AndNonTerminal andNonTerminal) {
		Code.loadConst(0);
		Code.putFalseJump(Code.ne, 0);
		andAddr.peek().add(Code.pc - 2);
	}
	
	@Override
	public void visit(CondTermList condTermList) {
		Code.putJump(0);
		int labelSkip = Code.pc - 2;
		
		for (Integer addr : andAddr.pop())
			Code.fixup(addr);
		
		Code.loadConst(0);
		Code.fixup(labelSkip);
	}
	
	@Override
	public void visit(OrBegin orBegin) {
		orAddr.push(new ArrayList<>());
	}
	
	@Override
	public void visit(OrNonTerminal orNonTerminal) {
		Code.loadConst(1);
		Code.putFalseJump(Code.ne, 0);
		orAddr.peek().add(Code.pc - 2);
	}
	
	@Override
	public void visit(ConditionList conditionList) {
		Code.putJump(0);
		int labelSkip = Code.pc - 2;
		
		for (Integer addr : orAddr.pop())
			Code.fixup(addr);
		
		Code.loadConst(1);
		Code.fixup(labelSkip);
	}
	
	private Stack<Integer> skipIf = new Stack<>();
	private Stack<Integer> skipElse = new Stack<>();
	
	@Override
	public void visit(Then then) {
		Code.loadConst(0);
		Code.putFalseJump(Code.ne, 0);
		skipIf.push(Code.pc - 2);
	}
	
	@Override
	public void visit(ElseOptEpsilon elseOpt) {
		Code.fixup(skipIf.pop());
	}
	
	@Override
	public void visit(ElseNonTerminal elseNonTerminal) {
		Code.putJump(0);
		skipElse.push(Code.pc - 2);
		Code.fixup(skipIf.pop());
	}
	
	@Override
	public void visit(ElseOptExist elseOpt) {
		Code.fixup(skipElse.pop());
	}
	
	
	private Stack<Integer> ternarySkipIf = new Stack<>();
	private Stack<Integer> ternarySkipElse = new Stack<>();
	
	@Override
	public void visit(TernaryNonTerminal ternary) {
		Code.loadConst(0);
		Code.putFalseJump(Code.ne, 0);
		ternarySkipIf.push(Code.pc - 2);
	}
	
	@Override
	public void visit(ColonNonTerminal colon) {
		Code.putJump(0);
		ternarySkipElse.push(Code.pc - 2);
		Code.fixup(ternarySkipIf.pop());
	}
	
	@Override
	public void visit(ConditionWithTernaryTernary ternary) {
		Code.fixup(ternarySkipElse.pop());
	}
	
	@Override
	public void visit(ExprTermary ternary) {
		Code.fixup(ternarySkipElse.pop());
	}
	
	private Stack<List<Integer>> endAddr = new Stack<>();
	
	private Stack<Integer> condAddr = new Stack<>();
	private Stack<Integer> codeAddr = new Stack<>();
	private Stack<Integer> statementAddr = new Stack<>();
	
	private Stack<Integer> switchDepth = new Stack<>();
	
	@Override
	public void visit(ForNonTerminal forNonTerminal) {
		endAddr.push(new ArrayList<>());
		switchDepth.push(0);
	}
	
	@Override
	public void visit(SemicolonCond semicolonCond) {
		condAddr.push(Code.pc);
	}
	
	@Override
	public void visit(SemicolonStat semicolonStat) {
		Code.loadConst(0);
		Code.putFalseJump(Code.ne, 0);
		endAddr.peek().add(Code.pc - 2);
		Code.putJump(0);
		codeAddr.push(Code.pc - 2);
		
		statementAddr.push(Code.pc);
	}
	
	@Override
	public void visit(ForAfterStatement forAfterStatement) {
		Code.putJump(condAddr.peek());
	}
	
	@Override
	public void visit(ForStart forStart) {
		Code.fixup(codeAddr.peek());
	}
	
	@Override
	public void visit(ForEnd forEnd) {
		Code.putJump(statementAddr.peek());
	}
	
	@Override
	public void visit(StatementFor statementFor) {
		List<Integer> toBeFixed = endAddr.pop();
		for (Integer addr : toBeFixed)
			Code.fixup(addr);
		
		condAddr.pop();
		codeAddr.pop();
		statementAddr.pop();
		
		if (!switchDepth.empty())
			switchDepth.pop();
	}
	
	@Override
	public void visit(StatementContinue statementContinue) {
		if (!switchDepth.empty()) {
			int depth = switchDepth.pop();
			for (int i = 0; i < depth; i++)
				Code.put(Code.pop);
		}
		
		Code.putJump(statementAddr.peek());
	}
	
	@Override
	public void visit(StatementBreak statementBreak) {
		Code.putJump(0);
		endAddr.peek().add(Code.pc - 2);
	}
	
	private Stack<Integer> nextCaseAddr = new Stack<>();
	private Stack<Integer> nextCaseBeginAddr = new Stack<>();
	
	@Override
	public void visit(SwitchNonTerminal switchNonTerminal) {
		endAddr.push(new ArrayList<>());
		nextCaseAddr.push(null);
		nextCaseBeginAddr.push(null);
		
		if (!switchDepth.empty())
			switchDepth.push(switchDepth.pop() + 1);
	}
	
	@Override
	public void visit(CaseNonTerminal caseNonTerminal) {	
		if (nextCaseAddr.peek() != null)
			Code.fixup(nextCaseAddr.peek());
	}
	
	@Override
	public void visit(NumberNonTerminal numberNonTerminal) {
		Code.put(Code.dup);
		Code.loadConst(numberNonTerminal.getN1());
		Code.putFalseJump(Code.eq, 0);
		nextCaseAddr.pop();
		nextCaseAddr.push(Code.pc - 2);
	}
	
	@Override
	public void visit(CaseBegin caseBegin) {
		if (nextCaseBeginAddr.peek() != null)
			Code.fixup(nextCaseBeginAddr.peek());
	}
	
	@Override
	public void visit(Case _case) {
		Code.putJump(0);
		nextCaseBeginAddr.pop();
		nextCaseBeginAddr.push(Code.pc - 2);
	}
	
	@Override
	public void visit(StatementSwitch statementSwitch) {
		if (!switchDepth.empty())
			switchDepth.push(switchDepth.pop() - 1);
		
		if (nextCaseAddr.peek() != null)
			Code.fixup(nextCaseAddr.pop());
		
		if (nextCaseBeginAddr.peek() != null)
			Code.fixup(nextCaseBeginAddr.pop());
		
		List<Integer> toBeFixed = endAddr.pop();
		for (Integer addr : toBeFixed)
			Code.fixup(addr);
		
		Code.put(Code.pop);
	}

}