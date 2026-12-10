#include <jni.h>
#include <llama.h>
#include <atomic>
#include <vector>
#include <string>
#include <memory>
#include <algorithm>
#include <chrono>

static llama_model* model = nullptr;
static std::atomic<bool> cancelled{false};
static bool initialized = false;
static std::string bytes(JNIEnv* env, jbyteArray a) {
    if (!a) return {};
    std::string s(env->GetArrayLength(a), '\0');
    env->GetByteArrayRegion(a, 0, static_cast<jsize>(s.size()), reinterpret_cast<jbyte*>(s.data()));
    return s;
}
static void fail(JNIEnv* env, const char* message) {
    env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), message);
}
extern "C" JNIEXPORT void JNICALL Java_br_com_iarobot_LocalBrain_loadNative(JNIEnv* env, jobject, jbyteArray path) {
    if (!initialized) { llama_backend_init(); initialized = true; }
    if (model) { llama_model_free(model); model = nullptr; }
    auto params = llama_model_default_params();
    params.n_gpu_layers = 0;
    params.load_mode = LLAMA_LOAD_MODE_MMAP;
    model = llama_model_load_from_file(bytes(env,path).c_str(), params);
    if (!model) fail(env, "Não foi possível carregar o GGUF.");
}
extern "C" JNIEXPORT void JNICALL Java_br_com_iarobot_LocalBrain_cancelNative(JNIEnv*, jobject) { cancelled.store(true); }
extern "C" JNIEXPORT void JNICALL Java_br_com_iarobot_LocalBrain_closeNative(JNIEnv*, jobject) {
    if (model) { llama_model_free(model); model = nullptr; }
}
extern "C" JNIEXPORT void JNICALL Java_br_com_iarobot_LocalBrain_resetCancelNative(JNIEnv*, jobject) { cancelled.store(false); }
extern "C" JNIEXPORT jint JNICALL Java_br_com_iarobot_LocalBrain_generateNative(JNIEnv* env, jobject self, jbyteArray input, jint threads, jint context, jint limit) {
    if (!model) { fail(env,"Importe um modelo primeiro."); return 0; }
    auto p = llama_context_default_params();
    p.n_ctx = context; p.n_batch = 128; p.n_ubatch = 128;
    p.n_threads = std::clamp(static_cast<int>(threads), 1, 2);
    p.n_threads_batch = 4;
    std::unique_ptr<llama_context, decltype(&llama_free)> ctx(llama_init_from_model(model,p), llama_free);
    if (!ctx) { fail(env,"Memória insuficiente para contexto."); return 0; }
    const auto* vocab = llama_model_get_vocab(model);
    auto prompt = bytes(env,input);
    int32_t count = llama_tokenize(vocab,prompt.data(),prompt.size(),nullptr,0,false,true);
    if (count >= 0) { fail(env,"Prompt inválido."); return 0; }
    count = -count;
    if (count + limit >= context) { fail(env,"Texto longo para o contexto configurado."); return 0; }
    std::vector<llama_token> tokens(count);
    int n = llama_tokenize(vocab,prompt.data(),prompt.size(),tokens.data(),count,false,true);
    if (n <= 0) { fail(env,"Falha na tokenização."); return 0; }
    for (int i=0; i<n; i+=128) {
        if (cancelled.load()) return 0;
        if (llama_decode(ctx.get(),llama_batch_get_one(tokens.data()+i,std::min(128,n-i))) != 0) {
            fail(env,"Falha no processamento do prompt."); return 0;
        }
    }
    auto sp = llama_sampler_chain_default_params();
    std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(llama_sampler_chain_init(sp),llama_sampler_free);
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_k(40));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_p(0.9f,1));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    jmethodID emit = env->GetMethodID(env->GetObjectClass(self),"onNativePiece","([B)V");
    if (!emit) return 0;
    int generated=0;
    for (;generated<limit && !cancelled.load();++generated) {
        llama_token t = llama_sampler_sample(sampler.get(),ctx.get(),-1);
        if (llama_vocab_is_eog(vocab,t)) break;
        char piece[256];
        int size=llama_token_to_piece(vocab,t,piece,sizeof(piece),0,false);
        std::vector<char> large;
        const char* data=piece;
        if (size<0) { large.resize(-size); size=llama_token_to_piece(vocab,t,large.data(),large.size(),0,false); data=large.data(); }
        if (size>0) {
            jbyteArray chunk=env->NewByteArray(size);
            if (!chunk) return generated;
            env->SetByteArrayRegion(chunk,0,size,reinterpret_cast<const jbyte*>(data));
            env->CallVoidMethod(self,emit,chunk);
            env->DeleteLocalRef(chunk);
            if (env->ExceptionCheck()) return generated;
        }
        if (llama_decode(ctx.get(),llama_batch_get_one(&t,1)) != 0) { fail(env,"Falha durante geração."); return generated; }
    }
    return generated;
}
