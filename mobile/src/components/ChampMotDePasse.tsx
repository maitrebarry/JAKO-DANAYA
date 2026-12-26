import React, { useState } from 'react';
import { View, TextInput, Pressable, type TextInputProps, type StyleProp, type ViewStyle, type TextStyle } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

type Props = Omit<TextInputProps, 'secureTextEntry' | 'style'> & {
  /** Fond, bordure, arrondi et marges du champ. */
  style?: StyleProp<ViewStyle>;
  textStyle?: StyleProp<TextStyle>;
  iconColor?: string;
};

/** Champ mot de passe avec un œil pour afficher ou masquer ce qui est tapé. */
export default function ChampMotDePasse({ style, textStyle, iconColor = '#6c757d', ...props }: Props) {
  const [visible, setVisible] = useState(false);
  return (
    <View style={[{ flexDirection: 'row', alignItems: 'center' }, style]}>
      <TextInput
        {...props}
        secureTextEntry={!visible}
        autoCapitalize="none"
        autoCorrect={false}
        style={[{ flex: 1, padding: 0 }, textStyle]}
      />
      <Pressable
        onPress={() => setVisible((v) => !v)}
        hitSlop={10}
        accessibilityRole="button"
        accessibilityLabel={visible ? 'Masquer le mot de passe' : 'Afficher le mot de passe'}
        style={{ paddingLeft: 8 }}
      >
        <Ionicons name={visible ? 'eye-off-outline' : 'eye-outline'} size={20} color={iconColor} />
      </Pressable>
    </View>
  );
}
