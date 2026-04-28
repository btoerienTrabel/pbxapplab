import { NativeEventEmitter, NativeModules } from 'react-native';

const { CallDetection } = NativeModules;
const emitter = new NativeEventEmitter(CallDetection);

export type CallState = 'RINGING' | 'OFFHOOK' | 'IDLE' | 'UNKNOWN';

export interface CallEvent {
  state: CallState;
  number: string;
}

export const startCallDetection = () => CallDetection.startListener();
export const stopCallDetection = () => CallDetection.stopListener();

export const onCallStateChange = (cb: (event: CallEvent) => void) =>
  emitter.addListener('CallStateChanged', cb);
