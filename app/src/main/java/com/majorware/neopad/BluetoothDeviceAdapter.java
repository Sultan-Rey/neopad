package com.majorware.neopad;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.majorware.neopad.databinding.ItemBluetoothDeviceBinding;

import java.util.ArrayList;
import java.util.List;

public class BluetoothDeviceAdapter extends RecyclerView.Adapter<BluetoothDeviceAdapter.ViewHolder> {

    public interface OnDeviceClickListener {
        void onDeviceClick(BluetoothDevice device);
    }

    private final List<BluetoothDevice> devices = new ArrayList<>();
    private final OnDeviceClickListener listener;
    private String connectedAddress = null;

    public BluetoothDeviceAdapter(OnDeviceClickListener listener) {
        this.listener = listener;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setConnectedAddress(String address) {
        this.connectedAddress = address;
        notifyDataSetChanged();
    }

    @SuppressLint("NotifyDataSetChanged")
    public void updateDevices(List<BluetoothDevice> newDevices) {
        devices.clear();
        if (newDevices != null) {
            devices.addAll(newDevices);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemBluetoothDeviceBinding binding = ItemBluetoothDeviceBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false
        );
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(devices.get(position));
    }

    @Override
    public int getItemCount() {
        return devices.size();
    }

    class ViewHolder extends RecyclerView.ViewHolder {
        private final ItemBluetoothDeviceBinding binding;

        ViewHolder(ItemBluetoothDeviceBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(BluetoothDevice device) {
            Context context = itemView.getContext();
            String name = context.getString(R.string.bt_device_default_name);

            if (HIDService.hasBluetoothConnectPermission(context)) {
                String devName = device.getName();
                if (devName != null && !devName.trim().isEmpty()) {
                    name = devName;
                }
            }

            boolean isConnected = (connectedAddress != null && connectedAddress.equalsIgnoreCase(device.getAddress()));
            boolean isBonded = (device.getBondState() == BluetoothDevice.BOND_BONDED);
            String status;
            if (isConnected) {
                status = context.getString(R.string.config_state_connected);
            } else if (isBonded) {
                status = context.getString(R.string.bt_device_bonded);
            } else {
                status = context.getString(R.string.bt_device_unbonded);
            }

            binding.tvDeviceName.setText(name);
            binding.tvDeviceAddress.setText(device.getAddress() + " • " + status);

            itemView.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onDeviceClick(device);
                }
            });
        }
    }
}
