import React, { useEffect, useRef, useState } from "react";
import { Alert, Linking, PermissionsAndroid, StyleSheet, Text, View } from "react-native";
import { formatInternationalPhone } from "../components/numberFormatter";
import { onCallStateChange, startCallDetection, stopCallDetection } from "../modules/CallDetection";

export default function HomeScreen() {
	const [status, setStatus] = useState("Waiting"); // 👈 default text
	const [callingNumber, setCallingNumber] = useState("");
	const [debugInfo, setDebugInfo] = useState("Initializing...");
	const lastKnownNumberRef = useRef("");

	useEffect(() => {
		const setup = async () => {
			try {
				let phoneStateGranted = await PermissionsAndroid.check(PermissionsAndroid.PERMISSIONS.READ_PHONE_STATE);
				let callLogGranted = await PermissionsAndroid.check(PermissionsAndroid.PERMISSIONS.READ_CALL_LOG);

				setDebugInfo(`Perms: PS=${phoneStateGranted}, CL=${callLogGranted}`);

				if (!phoneStateGranted || !callLogGranted) {
					const permissions: string[] = [];
					if (!phoneStateGranted) permissions.push(PermissionsAndroid.PERMISSIONS.READ_PHONE_STATE);
					if (!callLogGranted) permissions.push(PermissionsAndroid.PERMISSIONS.READ_CALL_LOG);

					const result = await PermissionsAndroid.requestMultiple(permissions as any);

					if (
						result[PermissionsAndroid.PERMISSIONS.READ_PHONE_STATE] === PermissionsAndroid.RESULTS.NEVER_ASK_AGAIN ||
						result[PermissionsAndroid.PERMISSIONS.READ_CALL_LOG] === PermissionsAndroid.RESULTS.NEVER_ASK_AGAIN
					) {
						// Send them to app settings
						Alert.alert(
							"Permissions Required",
							"Please enable Phone State and Call Log permissions in Settings to detect incoming calls.",
							[
								{ text: "Cancel", style: "cancel" },
								{ text: "Open Settings", onPress: () => Linking.openSettings() },
							],
						);
						return;
					}

					if (
						result[PermissionsAndroid.PERMISSIONS.READ_PHONE_STATE] !== PermissionsAndroid.RESULTS.GRANTED ||
						result[PermissionsAndroid.PERMISSIONS.READ_CALL_LOG] !== PermissionsAndroid.RESULTS.GRANTED
					) {
						setDebugInfo("Permissions denied by user");
						return;
					}
					setDebugInfo("Permissions granted after request");
				}

				console.log("Starting call detection...");
				const res = await startCallDetection();
				console.log("startCallDetection result:", res);
				setDebugInfo(`Listener started: ${res}`);

				console.log("Registering event listener...");
				const sub = onCallStateChange(({ state, number }) => {
					console.log("📞 Call event received:", { state, number });
					console.log("Call state changed:", state);
					console.log("Call number:", number);

					const effectiveNumber = number?.trim() || lastKnownNumberRef.current;
					if (number?.trim()) {
						lastKnownNumberRef.current = number;
					}

					setDebugInfo(`Event: ${state}, Number: ${effectiveNumber}`);

					if (state === "RINGING") {
						setStatus("Ringing");
						setCallingNumber(effectiveNumber);
					} else if (state === "IDLE") {
						setStatus("Waiting");
						setCallingNumber("");
						lastKnownNumberRef.current = "";
					} else if (state === "OFFHOOK") {
						setStatus("In Call");
						setCallingNumber(effectiveNumber);
					}
				});

				console.log("Event listener registered");

				return () => {
					sub.remove();
					stopCallDetection();
				};
			} catch (error) {
				console.error("Setup error:", error);
				setDebugInfo(`Error: ${error}`);
			}
		};

		setup();
	}, []);

	return (
		<View style={styles.container}>
			<Text style={styles.status}>{status}</Text>
			<Text style={styles.number}>{formatInternationalPhone(callingNumber) || "Unknown"}</Text>
			<Text style={styles.debug}>{debugInfo}</Text>
		</View>
	);
}

const styles = StyleSheet.create({
	container: {
		flex: 1,
		justifyContent: "center",
		alignItems: "center",
		backgroundColor: "#fff",
		paddingHorizontal: 20,
	},
	status: {
		fontSize: 32,
		fontWeight: "bold",
	},
	number: {
		fontSize: 24,
		marginTop: 16,
		color: "#666",
	},
	debug: {
		fontSize: 12,
		marginTop: 32,
		color: "#999",
		textAlign: "center",
	},
});
