import React, { useEffect, useState } from 'react';
import {
  Alert,
  Linking,
  PermissionsAndroid,
  StyleSheet,
  Text,
  View,
} from 'react-native';
import {
  onCallStateChange,
  startCallDetection,
  stopCallDetection,
} from '../modules/CallDetection';

export default function HomeScreen() {
  const [status, setStatus] = useState('Waiting'); // 👈 default text

  useEffect(() => {
    const setup = async () => {
      let granted = await PermissionsAndroid.check(
        PermissionsAndroid.PERMISSIONS.READ_PHONE_STATE,
      );

      if (!granted) {
        const result = await PermissionsAndroid.request(
          PermissionsAndroid.PERMISSIONS.READ_PHONE_STATE,
          {
            title: 'Phone State Permission',
            message: 'App needs access to detect incoming calls.',
            buttonPositive: 'Allow',
          },
        );

        if (result === PermissionsAndroid.RESULTS.NEVER_ASK_AGAIN) {
          // Send them to app settings
          Alert.alert(
            'Permission Required',
            'Please enable Phone permission in Settings to detect incoming calls.',
            [
              { text: 'Cancel', style: 'cancel' },
              { text: 'Open Settings', onPress: () => Linking.openSettings() },
            ],
          );
          return;
        }

        if (result !== PermissionsAndroid.RESULTS.GRANTED) return;
      }

      const res = await startCallDetection();
      console.log('startCallDetection result:', res);

      const sub = onCallStateChange(({ state }) => {
        console.log('Call state changed:', state);
        if (state === 'RINGING') setStatus('Ringing');
        else if (state === 'IDLE') setStatus('Waiting');
        else if (state === 'OFFHOOK') setStatus('In Call');
      });

      return () => {
        sub.remove();
        stopCallDetection();
      };
    };

    setup();
  }, []);

  return (
    <View style={styles.container}>
      <Text style={styles.status}>{status}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    justifyContent: 'center',
    alignItems: 'center',
    backgroundColor: '#fff',
  },
  status: {
    fontSize: 32,
    fontWeight: 'bold',
  },
});
