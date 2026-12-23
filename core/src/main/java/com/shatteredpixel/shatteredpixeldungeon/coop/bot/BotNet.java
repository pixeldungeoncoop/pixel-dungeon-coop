/*
 * Pixel Dungeon
 * Copyright (C) 2012-2015 Oleg Dolya
 *
 * Shattered Pixel Dungeon
 * Copyright (C) 2014-2026 Evan Debenham
 *
 * SPD Koop
 * Copyright (C) 2026 ceddie
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 */
package com.shatteredpixel.shatteredpixeldungeon.coop.bot;

import com.badlogic.gdx.Gdx;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;

/**
 * The trained net of the bot: a small convolution over the cells around the hero, joined with the numbers
 * of the situation. It says how good each of the bot's options is. Trained with the simulator, which
 * exports the weights (export.py there) as half precision numbers.
 */
class BotNet {

	private static final String FILE = "bot/partner.net";
	private static final int MAGIC = 0x50444231;

	static final int VIEW = 11, CHANNELS = 13;
	private static final int C1 = 32, C2 = 64, SIDE = (VIEW + 1) / 2, H1 = 384, H2 = 256;

	//a net from before some inputs were added only gets those it knows, they come first
	private final int channels, features;
	private final float[] conv1, bias1, conv2, bias2, body1, bodyBias1, body2, bodyBias2, policy, policyBias;

	private BotNet( DataInputStream in, int features, int options ) throws IOException {
		if (in.readInt() != MAGIC) throw new IOException( "not a bot net" );
		conv1 = read( in, 0 );
		channels = conv1.length / (C1 * 9);
		bias1 = read( in, C1 );
		conv2 = read( in, C2 * C1 * 9 );
		bias2 = read( in, C2 );
		body1 = read( in, 0 );
		this.features = body1.length / H1 - C2 * SIDE * SIDE;
		if (channels < 1 || channels > CHANNELS || conv1.length != C1 * channels * 9 || this.features < 1
				|| this.features > features || body1.length != H1 * (C2 * SIDE * SIDE + this.features)) throw new IOException( "the net has another shape" );
		bodyBias1 = read( in, H1 );
		body2 = read( in, H2 * H1 );
		bodyBias2 = read( in, H2 );
		policy = read( in, options * H2 );
		policyBias = read( in, options );
	}

	//null if there is no net or it doesn't fit, the bot then plays by its fixed rules
	static BotNet load( int features, int options ){
		try (DataInputStream in = new DataInputStream( new BufferedInputStream( Gdx.files.internal( FILE ).read() ) )){
			return new BotNet( in, features, options );
		} catch (Exception e){
			com.shatteredpixel.shatteredpixeldungeon.coop.net.Net.debug( "no bot net: " + e );
			return null;
		}
	}

	//expected: 0 if the net itself says how much there is
	private static float[] read( DataInputStream in, int expected ) throws IOException {
		int size = in.readInt();
		if (size < 0 || size > 4000000 || expected > 0 && size != expected) throw new IOException( "the net has another shape" );
		float[] result = new float[size];
		for (int i = 0; i < size; i++) result[i] = half( in.readUnsignedShort() );
		return result;
	}

	private static float half( int bits ){
		int exponent = bits >> 10 & 31, fraction = bits & 1023;
		float value = exponent == 0 ? fraction / 16777216f
				: (1 + fraction / 1024f) * (float) Math.pow( 2, exponent - 15 );
		return (bits & 0x8000) != 0 ? -value : value;
	}

	/** the value of every option, higher is better */
	float[] rate( float[] view, float[] features ){
		float[] a = convolve( view, channels, VIEW, conv1, bias1, C1, 1 );
		float[] b = convolve( a, C1, VIEW, conv2, bias2, C2, 2 );
		float[] joined = new float[b.length + this.features];
		System.arraycopy( b, 0, joined, 0, b.length );
		System.arraycopy( features, 0, joined, b.length, this.features );
		return layer( layer( layer( joined, body1, bodyBias1, true ), body2, bodyBias2, true ), policy, policyBias, false );
	}

	//3x3 with a border of zeros
	private static float[] convolve( float[] in, int channels, int size, float[] weights, float[] bias, int out, int stride ){
		int side = (size + stride - 1) / stride;
		float[] result = new float[out * side * side];
		for (int o = 0; o < out; o++){
			for (int y = 0; y < side; y++){
				for (int x = 0; x < side; x++){
					float sum = bias[o];
					for (int c = 0; c < channels; c++){
						int w = (o * channels + c) * 9;
						for (int dy = 0; dy < 3; dy++){
							int row = y * stride + dy - 1;
							if (row < 0 || row >= size) continue;
							for (int dx = 0; dx < 3; dx++){
								int col = x * stride + dx - 1;
								if (col < 0 || col >= size) continue;
								sum += weights[w + dy * 3 + dx] * in[(c * size + row) * size + col];
							}
						}
					}
					result[(o * side + y) * side + x] = Math.max( 0, sum );
				}
			}
		}
		return result;
	}

	private static float[] layer( float[] in, float[] weights, float[] bias, boolean relu ){
		float[] result = new float[bias.length];
		for (int o = 0, w = 0; o < result.length; o++){
			float sum = bias[o];
			for (float v : in) sum += weights[w++] * v;
			result[o] = relu ? Math.max( 0, sum ) : sum;
		}
		return result;
	}
}
