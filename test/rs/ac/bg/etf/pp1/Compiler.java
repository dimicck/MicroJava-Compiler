package rs.ac.bg.etf.pp1;

import java.io.BufferedReader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.Reader;

import org.apache.log4j.Logger;
import org.apache.log4j.xml.DOMConfigurator;

import java_cup.runtime.*;
import rs.ac.bg.etf.pp1.ast.*;
import rs.etf.pp1.mj.runtime.Code;
import rs.etf.pp1.symboltable.*;
import rs.etf.pp1.symboltable.concepts.Obj;
import rs.etf.pp1.symboltable.concepts.Struct;
import rs.ac.bg.etf.pp1.util.Log4JUtils;

public class Compiler {
	
	static {
		DOMConfigurator.configure(Log4JUtils.instance().findLoggerConfigFile());
		Log4JUtils.instance().prepareLogFile(Logger.getRootLogger());
	}
	
	public static void main(String[] args) throws Exception {
		Logger log = Logger.getLogger(Compiler.class);
		
		Reader br = null;
		try {
			
			
			String fileName = "test/test301.mj";
			File sourceCode = new File(fileName);
			
			log.info("Compiling source file: " + sourceCode.getAbsolutePath());
			
			// Initialize Lexer
			
			br = new BufferedReader(new FileReader(sourceCode));
			Yylex lexer = new Yylex(br);
			
			// Initialize Parser and form Abstract Symbol Tree
			
			MJParser parser = new MJParser(lexer);
			Symbol s = parser.parse();
			
			Program prog = (Program)(s.value);
			
			// ispis AST-a
			log.info(prog.toString(""));
			log.info("==================================================================");
			
			// Initialize symbol table
			Tab.init();
			
			// Create struct node for new type bool
			Struct boolType = new Struct(Struct.Bool);
			Obj boolObj = Tab.insert(Obj.Type, "bool", boolType);
			boolObj.setAdr(-1);
			boolObj.setLevel(-1);
			
			// Semantic analysis
			SemanticAnalyzer analyzer = new SemanticAnalyzer();
			prog.traverseBottomUp(analyzer);
			
			// Show table
			log.info("==================================================================");
//			tsdump();

			if (!parser.errorDetected && analyzer.valid()) {
				
				log.info("Parsiranje uspesno zavrseno :)");
				
				File objectFile = new File("test/program.obj");
				
				CodeGenerator generator = new CodeGenerator();
				prog.traverseBottomUp(generator);
				
				Code.dataSize = analyzer.getTotalVars();
				Code.mainPc = generator.getMainPC();
				Code.write(new FileOutputStream(objectFile));
				
				log.info("Generisanje koda uspesno zavrseno :)");
				
			} else {
				log.info("Parsiranje nije uspesno zavrseno!");
			}

		} finally {
			if (br != null) {
				try {
					br.close();
				}
				catch(IOException e) {
					log.error(e.getMessage(), e);
				}
			}
		}
	}

	public static void tsdump() {
		Tab.dump();
	}

}