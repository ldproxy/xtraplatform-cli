#include <napi.h>
#include <libxtracfg.h>
#include <cstdio>
#include <cstdlib>

using namespace Napi;

// Globale Variable für die Callback-Referenz
Napi::FunctionReference callbackRef;

// Called synchronously from inside xtracfg_execute on the JS main thread, with JVM frames
// on the stack below us, so a JS exception must never propagate out of here.
void Progress(const char* progress) {
  if (callbackRef.IsEmpty()) {
    return;
  }

  Napi::Env env = callbackRef.Env();
  Napi::HandleScope scope(env);

  try {
    callbackRef.Call(env.Global(), { Napi::String::New(env, progress) });
  } catch (const Napi::Error& error) {
    fprintf(stderr, "xtracfg progress listener threw: %s\n", error.Message().c_str());
  }
}


Napi::String ExecuteCommand(const Napi::CallbackInfo& info) {
  Napi::Env env = info.Env();

  // Überprüfen Sie die Anzahl der Argumente
  if (info.Length() < 1 || !info[0].IsString()) {
    Napi::TypeError::New(env, "String expected").ThrowAsJavaScriptException();
    return Napi::String::New(env, "");
  }

  // Holen Sie sich das Argument
  std::string command = info[0].As<Napi::String>().Utf8Value();

  // Rufen Sie die externe Funktion auf
  int err;
  char* result2 = xtracfg_execute(command.c_str(), &err);

  if (result2 == nullptr) {
    Napi::Error::New(env, "Error executing command: out of memory").ThrowAsJavaScriptException();
    return Napi::String::New(env, "");
  }

  std::string output(result2);
  free(result2);

  if (err != 0) {
    Napi::Error::New(env, "Error executing command: " + output).ThrowAsJavaScriptException();
    return Napi::String::New(env, "");
  }

  return Napi::String::New(env, output);
}

void Subscribe(const Napi::CallbackInfo& info) {
  Napi::Env env = info.Env();

  if (info[0].IsNull() || info[0].IsUndefined()) {
    xtracfg_progress_subscribe(nullptr);
    callbackRef.Reset();
    return;
  }

  if (!info[0].IsFunction()) {
    Napi::TypeError::New(env, "Function expected").ThrowAsJavaScriptException();
    return;
  }

  // Speichere die JavaScript-Funktion in der globalen Variable
  callbackRef = Napi::Persistent(info[0].As<Napi::Function>());

    // Registriere die Progress-Funktion bei der Bibliothek
  xtracfg_progress_subscribe(Progress);
}



void Cleanup(void* arg) {
  xtracfg_progress_subscribe(nullptr);
  callbackRef.Reset();
  xtracfg_cleanup();
}


Napi::Object Init(Napi::Env env, Napi::Object exports) {
  xtracfg_init();

  napi_add_env_cleanup_hook(env, Cleanup, nullptr);

  exports.Set(Napi::String::New(env, "execute"),
              Napi::Function::New(env, ExecuteCommand));
  exports.Set(Napi::String::New(env, "subscribe"),
              Napi::Function::New(env, Subscribe));
  return exports;
}

NODE_API_MODULE(addon, Init)

