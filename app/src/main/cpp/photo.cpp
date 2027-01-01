#include <jni.h>
#include <memory>
#include <cstring>
#include "tensorflow/lite/interpreter.h"
#include "tensorflow/lite/delegates/xnnpack/xnnpack_delegate.h"
#include "tensorflow/lite/model_builder.h"
#include "tensorflow/lite/interpreter_builder.h"
#include "tensorflow/lite/kernels/register.h"
#include "tensorflow/lite/core/kernels/builtin_op_kernels.h"

namespace {
struct Photo {
  std::unique_ptr<tflite::FlatBufferModel> model;
  tflite::MutableOpResolver ops;
  std::unique_ptr<TfLiteDelegate, decltype(&TfLiteXNNPackDelegateDelete)> delegate{nullptr, TfLiteXNNPackDelegateDelete};
  std::unique_ptr<tflite::Interpreter> engine;
};
}
extern "C" JNIEXPORT jlong JNICALL
Java_com_local_filemanager_data_PhotoModel_open(JNIEnv* env, jobject, jobject data, jfloatArray info) {
  auto p = std::make_unique<Photo>();
  const auto* bytes = static_cast<const char*>(env->GetDirectBufferAddress(data));
  if (!bytes || env->GetArrayLength(info) != 4) return 0;
  p->model = tflite::FlatBufferModel::BuildFromBuffer(bytes, env->GetDirectBufferCapacity(data));
  if (!p->model) return 0;
  using namespace tflite::ops::builtin;
  p->ops.AddBuiltin(tflite::BuiltinOperator_CONV_2D, Register_CONV_2D(), 1, 8);
  p->ops.AddBuiltin(tflite::BuiltinOperator_DEPTHWISE_CONV_2D, Register_DEPTHWISE_CONV_2D(), 1, 8);
  p->ops.AddBuiltin(tflite::BuiltinOperator_AVERAGE_POOL_2D, Register_AVERAGE_POOL_2D(), 1, 3);
  tflite::InterpreterBuilder builder(*p->model, p->ops);
  builder.SetNumThreads(2);
  auto config = TfLiteXNNPackDelegateOptionsDefault();
  config.num_threads = 2;
  config.flags |= TFLITE_XNNPACK_DELEGATE_FLAG_QU8 | TFLITE_XNNPACK_DELEGATE_FLAG_QS8 |
                  TFLITE_XNNPACK_DELEGATE_FLAG_ENABLE_LATEST_OPERATORS;
  p->delegate.reset(TfLiteXNNPackDelegateCreate(&config));
  if (builder(&p->engine) != kTfLiteOk || !p->engine || p->engine->AllocateTensors() != kTfLiteOk) return 0;
  if (p->delegate) {
    if (p->engine->ModifyGraphWithDelegate(p->delegate.get()) != kTfLiteOk) {
      p->engine.reset();
      if (builder(&p->engine) != kTfLiteOk || !p->engine) return 0;
    }
    if (p->engine->AllocateTensors() != kTfLiteOk) return 0;
  }
  auto* input = p->engine->input_tensor(0);
  auto* output = p->engine->output_tensor(0);
  if (!input || input->type != kTfLiteUInt8 || input->dims->size != 4 ||
      !output || output->type != kTfLiteUInt8 || output->params.scale <= 0) return 0;
  const float values[] = {float(input->dims->data[1]), float(output->bytes),
                          float(output->params.zero_point), output->params.scale};
  env->SetFloatArrayRegion(info, 0, 4, values);
  return reinterpret_cast<jlong>(p.release());
}
extern "C" JNIEXPORT jboolean JNICALL
Java_com_local_filemanager_data_PhotoModel_classify(JNIEnv* env, jobject, jlong address, jobject in, jobject out) {
  auto* p = reinterpret_cast<Photo*>(address);
  if (!p) return false;
  auto* input = p->engine->input_tensor(0);
  auto* output = p->engine->output_tensor(0);
  auto* source = env->GetDirectBufferAddress(in);
  auto* target = env->GetDirectBufferAddress(out);
  if (!source || !target || env->GetDirectBufferCapacity(in) != input->bytes ||
      env->GetDirectBufferCapacity(out) != output->bytes) return false;
  std::memcpy(input->data.raw, source, input->bytes);
  if (p->engine->Invoke() != kTfLiteOk) return false;
  std::memcpy(target, output->data.raw, output->bytes);
  return true;
}
extern "C" JNIEXPORT void JNICALL
Java_com_local_filemanager_data_PhotoModel_release(JNIEnv*, jobject, jlong address) {
  delete reinterpret_cast<Photo*>(address);
}
