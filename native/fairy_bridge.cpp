// Square Chess experiment: JNI adapter to the pinned Lichess UCI pipe wrapper.
// GPL-3.0-or-later. No move selection is implemented here.
#include <jni.h>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <deque>
#include <mutex>
#include <sstream>
#include <stdexcept>
#include <string>
#include <thread>
#include "fairy/include/multistockfish_variant/stockfish_variant.h"
#include "fairy/src/uci.h"

namespace {
std::mutex operationMutex, writeMutex, outputMutex;
std::condition_variable outputReady;
std::deque<std::string> lines;
std::thread engineThread, readerThread;
bool running=false, ended=false;
std::atomic<unsigned> stopEpoch{0};
std::string capabilities, metrics;
std::string text(JNIEnv* env,jstring value) {
    const char* raw=env->GetStringUTFChars(value,nullptr);
    std::string result(raw);env->ReleaseStringUTFChars(value,raw);return result;
}
void send(const std::string& command) {
    std::lock_guard<std::mutex> guard(writeMutex);
    std::string message=command+"\n";
    if(stockfish_variant_stdin_write(message.data())!=static_cast<ssize_t>(message.size()))
        throw std::runtime_error("Fairy UCI write failed");
}
std::string readUntil(const std::string& prefix,int timeoutMs,std::string* transcript=nullptr) {
    auto deadline=std::chrono::steady_clock::now()+std::chrono::milliseconds(timeoutMs);
    std::unique_lock<std::mutex> lock(outputMutex);
    for(;;) {
        if(!outputReady.wait_until(lock,deadline,[]{return !lines.empty() || ended;}))
            throw std::runtime_error("Fairy UCI timeout waiting for "+prefix);
        if(lines.empty()) throw std::runtime_error("Fairy engine exited before "+prefix);
        std::string line=std::move(lines.front());lines.pop_front();
        if(transcript) *transcript+=line+"\n";
        if(line.rfind(prefix,0)==0) return line;
    }
}
void reader() {
    std::string pending;
    while(char* chunk=stockfish_variant_stdout_read()) {
        pending+=chunk;
        std::lock_guard<std::mutex> lock(outputMutex);
        size_t end;
        while((end=pending.find('\n'))!=std::string::npos) {
            lines.push_back(pending.substr(0,end));pending.erase(0,end+1);
        }
        outputReady.notify_all();
    }
    std::lock_guard<std::mutex> lock(outputMutex);ended=true;outputReady.notify_all();
}
/** The last UCI_Chess960 value sent to the engine. */
static bool chess960Sent=false;
void option(const std::string& name,const std::string& value) {send("setoption name "+name+" value "+value);}
void throwJava(JNIEnv* env,const std::exception& error) {
    env->ThrowNew(env->FindClass("java/lang/IllegalStateException"),error.what());
}
void shutdown() {
    if(!running) return;
    send("stop");send("quit");
    if(engineThread.joinable()) engineThread.join();
    if(readerThread.joinable()) readerThread.join();
    running=false;
}
}
extern "C" JNIEXPORT void JNICALL Java_com_dataespresso_squarechess_NativeEngine_start(JNIEnv* env,jobject,jstring) {
    std::lock_guard<std::mutex> guard(operationMutex);
    try {
        if(running) return;
        if(stockfish_variant_init()!=0) throw std::runtime_error("Fairy pipe initialisation failed");
        {std::lock_guard<std::mutex> lock(outputMutex);lines.clear();ended=false;}
        running=true;
        readerThread=std::thread(reader);
        engineThread=std::thread([]{stockfish_variant_main();});
        capabilities.clear();send("uci");readUntil("uciok",10000,&capabilities);
        if(capabilities.find("option name Skill Level type spin default 20 min -20 max 20")==std::string::npos)
            throw std::runtime_error("Unexpected Fairy Skill Level range");
        option("UCI_Variant","chess");option("UCI_Chess960","false");chess960Sent=false;
        option("Threads","1");option("Hash","16");option("Ponder","false");
        option("Use NNUE","false");option("UCI_LimitStrength","false");option("MultiPV","8");
        send("isready");readUntil("readyok",10000);
    } catch(const std::exception& e) {try{shutdown();}catch(...){} throwJava(env,e);}
}
extern "C" JNIEXPORT jstring JNICALL Java_com_dataespresso_squarechess_NativeEngine_search(JNIEnv* env,jobject,jstring fen,jstring moves,jint skill,jint multiPv,jint millis) {
    std::lock_guard<std::mutex> guard(operationMutex);
    try {
        if(!running) throw std::runtime_error("Fairy is not started");
        const auto epoch=stopEpoch.load();
        // The app maps difficulty levels to engine options; no move selection happens here.
        if(skill<-20 || skill>20 || multiPv<1 || multiPv>8) throw std::runtime_error("Invalid Fairy search options");
        option("UCI_LimitStrength","false");option("Skill Level",std::to_string(skill));
        option("MultiPV",std::to_string(multiPv));
        const auto history=text(env,moves);
        const auto position=text(env,fen);
        // Chess960 (Chess960.kt): the castling rights name rooks by file (Shredder-FEN), and castles
        // are the king onto its rook. The option follows each position; it is sent only when it changes.
        {
            std::istringstream fields(position);std::string board,side,castling;fields>>board>>side>>castling;
            bool chess960=false;
            for(char c:castling) if((c>='A'&&c<='H')||(c>='a'&&c<='h')) chess960=true;
            if(chess960!=chess960Sent) {option("UCI_Chess960",chess960?"true":"false");chess960Sent=chess960;}
        }
        send("position fen "+position+(history.empty()?"":" moves "+history));
        if(epoch!=stopEpoch.load()) return env->NewStringUTF("error:cancelled");
        // Synchronise before searching so any output left over from an earlier
        // command cannot be taken as this search's bestmove. Leftovers are kept in
        // the metrics as "stale:" lines; with the sfio fix none are expected.
        std::string pending;
        send("isready");readUntil("readyok",10000,&pending);
        metrics.clear();
        std::istringstream leftovers(pending);std::string line;
        while(std::getline(leftovers,line)) if(line!="readyok") metrics+="stale:"+line+"\n";
        send("go movetime "+std::to_string(millis));
        if(epoch!=stopEpoch.load()) send("stop");
        auto best=readUntil("bestmove ",millis+10000,&metrics);
        std::istringstream parser(best);std::string label,move;parser>>label>>move;
        return env->NewStringUTF(move.c_str());
    } catch(const std::exception& e) {try{send("stop");}catch(...){} throwJava(env,e);return nullptr;}
}
extern "C" JNIEXPORT void JNICALL Java_com_dataespresso_squarechess_NativeEngine_stop(JNIEnv* env,jobject) {
    ++stopEpoch;
    try {if(stockfish_variant_phase()==SF_PHASE_UCI_LOOP) send("stop");}catch(const std::exception& e){throwJava(env,e);}
}
extern "C" JNIEXPORT void JNICALL Java_com_dataespresso_squarechess_NativeEngine_newGame(JNIEnv* env,jobject) {
    std::lock_guard<std::mutex> guard(operationMutex);
    try {if(running){send("ucinewgame");send("isready");readUntil("readyok",10000);}}catch(const std::exception& e){throwJava(env,e);}
}
extern "C" JNIEXPORT void JNICALL Java_com_dataespresso_squarechess_NativeEngine_close(JNIEnv* env,jobject) {
    std::lock_guard<std::mutex> guard(operationMutex);
    try {shutdown();}catch(const std::exception& e){throwJava(env,e);}
}
extern "C" JNIEXPORT jstring JNICALL Java_com_dataespresso_squarechess_NativeEngine_capabilities(JNIEnv* env,jobject) {
    std::lock_guard<std::mutex> guard(operationMutex);return env->NewStringUTF(capabilities.c_str());
}
extern "C" JNIEXPORT jstring JNICALL Java_com_dataespresso_squarechess_NativeEngine_metrics(JNIEnv* env,jobject) {
    std::lock_guard<std::mutex> guard(operationMutex);return env->NewStringUTF(metrics.c_str());
}
extern "C" JNIEXPORT jstring JNICALL Java_com_dataespresso_squarechess_NativeEngine_configuration(JNIEnv* env,jobject) {
    std::lock_guard<std::mutex> guard(operationMutex);
    using FairyStockfish::Options;
    std::string config="skill="+std::to_string(int(Options["Skill Level"]))+
        ";multipv="+std::to_string(int(Options["MultiPV"]))+
        ";threads="+std::to_string(int(Options["Threads"]))+
        ";hash="+std::to_string(int(Options["Hash"]))+
        ";nnue="+std::to_string(int(Options["Use NNUE"]))+
        ";limitStrength="+std::to_string(int(Options["UCI_LimitStrength"]));
    return env->NewStringUTF(config.c_str());
}
